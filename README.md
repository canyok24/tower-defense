# Emberwatch

A vertical tower defense game for Android, written in Kotlin. One watchtower stands at the bottom of a tall portrait screen and fires upward at endless waves of geometric shapes coming down from the top. When the wall falls you go back to the menu, spend what you earned, and run again.

Package: `com.toasteralley.emberwatch` · minSdk 24 · target/compile SDK 35 · Play Billing Library 8.3.0.

---

## Dec 26, 2026: Health, Heal, Research Bay at Stage 1 Wave 40, Ricochet caps, Shield starters

- **In-tile explanations.** Every Research Bay tile and every Blessing shows a brief one-line explanation in its tile. Each of the nine Ancients carries a detailed description: what it does, what it overlaps with, and which other systems it reaches.
- **Health and Heal.** The Shield health and regeneration stats are named **Health** and **Heal** everywhere, including Health Research, Heal Research, Health / Heal Mastery, Health / Heal Overdrive, and the Health and Heal Blessings. Saves written under the earlier names keep their levels: Workshop, Research Bay, Mastery, Blessing bans and run snapshots are read and moved to the new keys.
- **Research Bay unlock.** The whole Research Bay opens at **Stage 1 Wave 40** (was Stage 1 Wave 100). Its locked text reads "Unlocks at Stage 1 Wave 40". Wave Tempo still opens at Stage 1 Wave 100.
- **Ricochet caps.** Ricochet chance rises evenly from 10% at L1 to **65%** at the Research Bay max L58 (was 75%). Ricochet jumps to at most **10** enemies: jumps are `min(1 + l, 10)`, and the Blessing Ricochet Targets bonus cannot push past 10.
- **Shield starters.** A fresh save starts with **Health** and **Heal** on the Shield tab. **Barrier** and **Emberplate** are bought once with Ember: 77 Ember each (The Tower's 75-coin unlock +2%). Saves written while Emberplate was a starter keep it open (carry-over flag `emberplateStarterCarried`).
- **Emberplate pricing.** Emberplate no longer gets the 10x early Shield discount; it pays its full original price from level 1 (its earlier price, or the scaled reference Defense Absolute curve wherever that is cheaper, which it is from L0 on). Other Shield upgrades keep the early discount.

## Wave timing (Wave Tempo)

- **Wave length.** Each wave spawns its mobs over a spawn window, then a **7.00 s breather** with no new wave spawns follows before the next wave starts. With no Wave Tempo research, the spawn window is **26.00 s** at 1x on every stage from wave 1, so one wave cycle is **33.00 s**. The breather runs inside the wave engine only: the battlefield shows no cooldown timer, countdown or bar.
- **Wave Tempo (Research Bay, Core tab): 25 levels.** Each level takes exactly **0.52 s** off the spawn window, from **26.00 s at L0** down to **13.00 s at L25**. The 7.00 s breather stays the same at every level, and the Rune of Tempo also shortens only the spawn window (never below half).
  - **Research time:** all 25 levels together take exactly **7 days** before research speed bonuses. The levels rise smoothly from about 0.79 h for L1 to about 22.6 h for L25.
  - **Ember cost:** 500,000 for L1, rising smoothly to 2,204,272 for L25, **28,931,722 Ember in total** (the first 25 levels of the earlier cost curve).
- **Unlock:** Wave Tempo opens at **Stage 1 Wave 100** (it used to open when Stage 4 unlocked). Its locked text reads "Unlock at Stage 1 Wave 100". A save that already owns levels keeps it open.
- **Walking speed:** mobs walk at their normal speed (1x) at every Wave Tempo level, since the old speed-up only applied to waves shorter than 4.00 s. Attack rates and Repulse push distance are not changed.
- **Spawning:** each wave's mobs (6 on wave 1 up to 100 from wave 500) are spread over its spawn window. The old 0.5 s spawn pause every 10 seconds of run time is off. If the screen has no room, a mob stays owed and spawns on a later step; it is lost only if its spawn window ends first. Waves advance on the timer even while mobs are alive and never end early when the field is clear.
- **Live mobs on screen:** the old fixed limit of 100 live mobs is replaced by a limit worked out from the measured crossing time of the slowest regular mob (9.48 s at 4.00 s waves). The limit never drops below **301 live mobs** (3 x 100 plus one boss slot) at every Wave Tempo level, so leftovers from the previous wave and its breather never cost a wave its spawns. **500** is the absolute limit (`GameEngine.MAX_MOBS`). If a tower cannot kill and the screen is full at 301, mobs still owed are dropped when their wave ends.
- **Saves:** an owned Wave Tempo level is kept, capped at 25. A research in progress aimed past L25 ends at L25 instead of getting stuck. There is no save version bump.
- **Performance:** Ricochet and Firechain now pick each next target in one pass without building a list, with identical combat results (`ChainTargetingParityTest`).
- Tests: `WaveTempoTest`, `FastWavesTest` (full waves spawn at Wave Tempo L0 and L25 on Stages 1-5, capacity 301, normal walking speed, Repulse unchanged), `ChainTargetingParityTest`, `MobCountCurveTest`.

## Changelog

**Chain Barrage Workshop Ember price rework** (Dec 22, 2026, local only)

- **Chain Barrage Ember prices rebuilt.** Levels 1-20 are gentle and rise about x1.35 per level: L1 200; L5 665; L10 2,981; L15 13,374; L20 60,000 Ember. From level 21 each level costs a multiple of the one before that grows smoothly, from about x1.345 at L21 to about x1.53 at L49, with no jump at L21: L21 80,693; L30 1,384,819; L40 49,334,783; L49 1,875,181,807. Levels 50-99, opened by Chain Barrage Research, continue from L49 without a jump but with steps that ease smaller: L50 2,752,248,140; L75 57,224,565,350; L99 66,214,881,331, so every level stays under 1 trillion Ember. Totals: L1-20 230,794; L1-49 5,525,454,411 (about 5.5 billion); L1-99 about 2.345 trillion. The 5.5 billion total is about a tenth of the higher rough estimate (about 0.8 billion to 55 billion, depending on how the simulated player picked stages) of the Ember a free player has earned in total by Stage 5 Wave 1,000, so maxing the Workshop lands around there. No level costs more than before. All prices are whole Ember and rise every level. The old x100 steps from level 13 are gone. Existing saves keep their Chain Barrage levels, with no refunds. The Stage 3 Wave 20 unlock, the in-run Cash price and Chain Barrage Research prices are unchanged. Bulk buys (x10/x25/x50/x100/Max) sum the same per-level prices.

**1.3.68** (versionCode 72)

- **Hub Ember Bonus card removed.** The main menu no longer shows the Ember Bonus card, ring gauge, total or source list. The title, stage selector and Battle button move up, and the right-edge Menu button sits below the settings row. Ember multiplier gameplay is unchanged.
- **Six finished feature streams merged:** Burnished Gold bottom bar, centred hub and compact right-edge sidebar level with EMBER BONUS; Assault rename to Strike Rate / Strike Distance; Workshop Strike Distance cap L200 (25% of the way to the top at L0, 100% at L200); in-run tower lock (the upgrade panel overlays the battlefield, slightly transparent, and the tower stays put); the Ember Tower Ancient (first stat **Ember Multiplier**); **Requisition** and **Hive** Ancients (nine playable).
- **Magma Pool reworked** into a lava amplification zone: tower hits on enemies in the lava deal × Damage (30 levels, x9.70 at L0 → x780 at L22 → x8,364.77 at L30), new 4th stat **Ember Multiplier** (x1.0 → x4.0), +25% Tribute while active, lava blanket covering 35% → 85% of the field, **Magma Pool Cooldown Research** (15 levels, -2 s each) for a 10 s max cooldown, and Magma Pool+ gives +50% burn damage from tower hits instead of a slow.
- **Ashfall reworked** into a top-down ash-wind band with a new 4th stat **Coverage** (20% → 60%) and **Ashfall Coverage Research** (10 levels, +2.5% each) for up to 85% of the field.
- **Firechain** draws fiery jagged link arcs between chained enemies.
- **Ancient unlock ladder:** 500, 1,000, 1,950, 3,100, 4,400, 5,650, 6,850, 7,750, 8,674 Mithril by slot order, **39,874** Mithril for all nine.
- **Ancients tab:** locked Ancients show their name only inside the unlock tile, no "(locked)" text, and locked unlock / Plus buttons show the Mithril price.

**1.3.67** (versionCode 71)

- **Assault rename.** The Assault upgrades **Fire Rate** and **Distance** are now **Strike Rate** and **Strike Distance**, so the Stage 1 Assault starters read Strike, Strike Rate and Strike Distance. Their Research Bay lines, Overdrives and Mastery follow (Strike Rate Research, Strike Distance Research, Strike Rate Overdrive, Strike Distance Overdrive, Strike Rate Mastery). Display only: enum identifiers and save keys are unchanged, so saved games keep their levels.
- **Burnished Gold main-menu UI.** The main-menu hub uses the corner-cut square tile design (top-left and bottom-right corners cut) in **Burnished Gold** (#E8B858 / #D4A243 rim on black), with the active / maxed state in bright gold #FFD859 and Warm Cream labels. Battles keep the Ember Orange + Warm Cream look. The bottom-bar **Workshop** icon is the cropped "#3 BURNISHED GOLD" art, and The Forge and Ancients icons are recoloured to gold / cream, so no blue or purple is left in the hub. Every menu surface uses the corner-cut tile: hub, side menu and its edge tab, Settings, Workshop tile grid, in-run upgrade panel cells, tabs and buy-amount chips, Research Bay tiles, Ancients, The Forge, milestones, stats, Finish Now, list rows, buttons and confirmation / search dialogs. Shared style: ui/HubTileStyle.kt (TileKit). BattleTileButton is now an AppCompatButton.
- **Workshop opens directly.** Tapping the bottom-bar **WORKSHOP** icon opens the Workshop straight away on the last viewed tab, with no home-screen pop-up tray. The **Assault / Shield / Vault** switcher sits at the bottom of the Workshop panel, just above the main bottom bar (active tab #FFD859), and the Workshop grid content is lowered by 160 dp for thumb reach.
- **Responsive Workshop grid.** The Assault / Shield / Vault grids use 2 columns on a ~360 dp phone, 3 on 540 dp+, and 4 on 720 dp+. Tiles still buy on tap with no pop-up, and stage-locked tiles stay dimmed and cannot be bought.
- **Upper-right slide-out menu.** A slim right-edge tab (18 dp visible strip, 48 dp touch target) opens the compact upper-right sidebar with **Research Bay**, **Guild**, **Mail**, **Leaderboards** and **Settings**.
- **7-Bay Research Bay with progressive reveal.** Bays 1-4 are free on every save (debug Reset All also returns to the 4 free bays). Bay 5 costs 7,500 Diamonds, Bay 6 22,500 Diamonds and Bay 7 75,000 Diamonds, and only the next locked bay is shown. Tapping a bay opens its research picker; picking a line starts it on tap with no start pop-up, and a busy bay says "Bay N is busy". Existing saves are raised to at least 4 bays.
- **Store Promotions.** A Promotions section (coming soon) sits at the top of the Store.
- **Vault rename.** The third Workshop tab, formerly **Cinderbank**, is now **Vault** everywhere it is shown: bottom bar, Workshop switcher, in-run panel title, Research Bay group, Mastery category and **Free Vault** (with **Free Vault Research**). Display only: enum identifiers and save keys are unchanged, so saved games keep their levels.
- Includes everything from 1.3.66 (Emberplate shared block pool, Stage 1-5 unlocks, no dead upgrade levels) and 1.3.64-1.3.65 (pop-ups only for Diamonds, plain-English names, Chain Barrage guaranteed shots, Firestorm Chance 5% to 50%).

**1.3.66** (versionCode 70)

- **Emberplate blocks total incoming damage.** Emberplate (Shield) no longer subtracts its block from every single enemy hit. It is now a shared block pool: all enemies hitting the tower draw from the same pool, the pool starts full, and it refills continuously at the Emberplate value per second (never above it). Example: 30 hits of 300 in one burst (9,000 total) against Emberplate 30 block 30 in total and let 8,970 through. Incoming damage of 2,000/s against Emberplate 2,000 is fully blocked; 4,000/s against Emberplate 2,000 lets 2,000/s through. Buying Emberplate during a run adds the gained block to the pool right away. Barrier still applies first (halved vs piercing), and Counterfire, Fortification, Last Stand and health work as before. The Emberplate description reads as total block per second. The tile value shows a plain positive number, such as `35` or `10K`, meaning how much incoming damage Emberplate blocks (no leading `-` and no `/s total`). Contact cooldown is unchanged (1 s, bosses 1.5 s). Built on 1.3.65.

- **Stage-gated unlocks for the public release.** Upgrades in Assault, Shield and Vault, and Research Bay projects, now open as stages are unlocked. Only 5 stages are released, so the gates run from Stage 1 to Stage 5. Locked Workshop tiles are dimmed and show "Locked" plus "Stage X"; locked in-run Cash cells show "Stage X"; locked Research Bay rows say "Unlock at Stage X". Locked items cannot be bought or started.
- **Existing saves are safe:** an upgrade that already has permanent levels stays usable, and so does a research line that already has levels, is running, or whose upgrade is owned.

  | Stage | Assault | Shield | Vault | Research Bay (meta projects) |
  |---:|---|---|---|---|
  | 1 | Strike, Strike Rate, Strike Distance | Health, Heal | Tribute | Game Speed, Mind of the Flame, Research Discount, Starting Cash, Wave Tempo (at Stage 1 Wave 100) |
  | 2 | Firestrike | Barrier, Repulse | Ember Gain, Tribute Per Wave, Wave Ember, Rekindle | Ember Rounds, Health Research, Rapid Breech, Projectile Velocity, Strike / Strike Rate / Strike Distance / Health / Heal / Tribute Overdrive |
  | 3 | Chain Barrage, Firestorm, Firestorm Chance | Counterfire, Drain, Fortification | Rekindle Cap, Extra Heal Chance, Interest Per Wave, Interest Cap | Ember Ledger, Ember Siphon, Multi-Buy, Barrier / Ember Gain / Interest Overdrive |
  | 4 | Ricochet, Echo Reach, Splash | Phoenixwall, Satellites, Wisp Whirl | Free Assault / Shield / Vault, Boss Heal Chance | Boss Frequency, Auto Restart, Ghost Garrison, Wave Tempo |
  | 5 | Burn, True Damage, Slagmelt, Flashpoint | Pulse Rate, Pulse Damage, Pulse Distance, Charges, Charge Drop, Charge Yield, Charge Blast, Last Stand | D-Wave, Smokescreen, Firebreak | Chrono Leap, Rift Odds, Watchfire Convergence, Instant Ember, The Forge Research |

  Each Workshop research line opens at the same stage as its upgrade.

- **No dead upgrade levels** across Assault, Shield and Vault. Research Bay levels past the base cap that were stuck at old caps now keep improving: Barrier past 90%, Counterfire past 200%, Drain past 5%, Repulse past 50% (its push keeps growing past 100% chance), Last Stand past 30%, Phoenixwall past its 8 s / 5%/s floors, Interest Per Wave past 10%, all three Free Assault / Shield / Vault upgrades past 80% (+0.05% each, up to 99%), D-Wave (chance keeps rising to 100% and reaches one more wave back per Research Bay level), Rekindle and Rekindle Cap past their caps, and Boss Heal Chance past 100% (boss heals heal more).
- **Heal** past its 2.8% of max health/s ceiling keeps growing slowly (logarithmic) instead of going flat. **Strike Distance** past L90 (the whole field is already covered) adds +0.25% tower damage per level.
- **Upgrades that did nothing on a fresh save now work on their own:** Flashpoint brings +0.25% super-crit chance per level; Phoenixwall adds its own fortification (5% + 0.1%/level of max health); Wisp Whirl brings one satellite; Pulse Distance or Pulse Damage starts a slow pulse (every 12.0 s); Charge Yield / Charge Blast lay charges every 12 s and Charge Drop charges detonate without Charges; Charge Yield's bonus now adds on top of Charges; Interest Cap adds +0.02% interest per level; Rekindle Cap adds +0.1% heal per level; Extra Heal Chance and Boss Heal Chance heal at least 10% with Rekindle at 0. Rekindle held below its heal by the cap, and Rekindle Cap past 100%, pay extra wave-end cash. Firestorm keeps its 1.3.59 design (Firestorm Chance is its trigger).
- New regression test `NoDeadUpgradeLevelsTest` checks every active upgrade at every level up to its research max.

**1.3.65** (versionCode 69)

- **Chain Barrage extra shots are now guaranteed.** Every Chain Barrage level adds **+1 guaranteed extra shot** on every shot, with no chance roll: L0 none, L1 +1 extra, L2 +2 extra, and so on (+1 per level up to the research max L99). The tile shows `+N extra` and no longer shows a percent chance. The percent-chance mechanic is removed completely. The retired legacy extra-target line stays retired and keeps its save key, but its saved levels no longer add chance or extra shots, so old saves that relied on it lose those extra shots.
- **New Chain Barrage Ember prices.** L1 2,000; L2 10,000; L3 40,000; L4 100,000; L5 250,000; L6 250,000; L7 500,000; L8 1,000,000; L9 10,000,000; L10 1B; L11 100B; L12 10T; from L13 on each level costs x100 the previous price (finite up to L99). This replaces the old `150 x 1.22^L` curve and the x3 wall from level 10. In-run Cash prices are unchanged.
- **New Assault order:** Strike, Strike Rate, Strike Distance, Firestrike, Chain Barrage, Firestorm, Firestorm Chance, Ricochet, Echo Reach, Flashpoint, Slagmelt, Splash, True Damage, Burn.
- **Firestorm Chance curve rewritten.** 0% at L0, **5% at L1**, rising evenly every level to **exactly 50% at the base cap L85** (base cap raised from 60 to 85). Firestorm Chance Research still adds +0.1% per level (up to +20%), but the combined chance is capped at 50%, so research only helps while the Workshop chance is below 50%. Built on 1.3.64.

**1.3.64** (versionCode 68)

- **Workshop research times for the first 10 levels are faster and follow a new curve.** Research Bay lines for the Assault, Shield and Vault Workshop upgrades (Strike, Strike Rate, Strike Distance, Heal, Barrier, Emberplate and the rest) now take: L1 3 min, L2 15 min, L3 45 min, L4 1 h, L5 1.5 h, L6 2.5 h, L7 4 h, L8 5.5 h, L9 7.5 h, L10 10 h. From L11 on, the time grows smoothly (geometrically) from 10 h at L10 up to 7 days at the last level, always increasing. Ember costs and every other research line (Game Speed, Mind, Discount, Overdrives, The Forge, unique labs) are unchanged.
- **Firestrike tile shows a multiplier.** The Assault **Firestrike** tile now reads `x1.00` at L0, `x1.01` at L1 and `x1.80` at L100 instead of `+X.X% at range 1`; the Firestrike bonus formula and combat math, and Strike Distance, are unchanged. Built on 1.3.63.
- **Pop-ups only for Diamonds.** Assault, Shield and Vault upgrades (Workshop tiles on the home screen and the in-run Cash upgrade panel) buy on tap with no details or confirmation pop-up; press and hold still repeats the buy. Starting a Research Bay research also starts on tap again, with no **Start research?** Okay pop-up (the Okay pop-up added by the earlier unreleased pop-up change is removed), and hold-to-repeat works on a line that is not running yet. The **Finish Now** Diamond-cost card in the Research Bay is unchanged and stays the Diamond confirmation. Menus the player opens on purpose (Settings, side menu, Milestones, Stats, Store, Research search, Settings reset confirmations, game over) are unchanged. Code: `ui/WorkshopGridUi.kt`, `ui/PanelRows.kt`.

- **Plain-English upgrade names** for Vault and the Research Bay Multi-Buy line. Display only: save keys and enum identifiers are unchanged, so saved games keep their levels. Assault and Shield names are unchanged.

| Before (1.3.63) | After (1.3.64) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Stoker's Pay | **Tribute Per Wave** |
| Afterglow | **Wave Ember** |
| Ember Yield | **Interest Per Wave** |
| Spark Gift: Assault | **Free Assault** |
| Spark Gift: Shield | **Free Shield** |
| Spark Gift: Vault | **Free Vault** |
| Ashdrop Chance | **Extra Heal Chance** |
| Boss Ashdrop | **Boss Heal Chance** |
| Yield Ceiling | **Interest Cap** |
| Tribute | Tribute (already plain) |
| Bellows Draw (Research Bay, Core) | **Multi-Buy** (short tile caption "Multi-Buy") |

- Their Research Bay lines, the Interest Per Wave Mastery line, and the Interest Overdrive description follow the new names.
- The stats screens now say "Healed: bonus heals" instead of "Healed: ashdrops".
- Kept as they are: D-Wave, Rekindle, Rekindle Cap, Smokescreen, Firebreak, Ember Gain, and every Assault and Shield name.

**1.3.63** (versionCode 67)

- **Game Speed is capped at 15x, and level 1 now unlocks 1.5x.** Research Bay **Game Speed** still has exactly 15 levels (`Lv 0 / 15` ... `Lv 15 / 15`), but the speeds are now: L0 1x (always free), L1 **1.5x**, L2 2x, L3 3x, ... L14 14x, L15 **15x**. The old 16x top speed is gone. The in-run speed button cycles 1x, 1.5x, 2x, ... up to the researched top speed and wraps back to 1x; the button shows `1.5x` and whole speeds without `.0`.
- **New Game Speed Ember prices.** Levels 1-5 are much cheaper, and levels 7-15 grow x2.5 per level:

  | Level | Unlocks | Ember cost | Research time |
  |---:|---:|---:|---|
  | 1 | 1.5x | 150 | 1 min |
  | 2 | 2x | 1,500 | 5 min |
  | 3 | 3x | 20,000 | 30 min |
  | 4 | 4x | 100,000 | 1 h |
  | 5 | 5x | 250,000 | 10 h |
  | 6 | 6x | 1,000,000 | 30 h |
  | 7 | 7x | 2,500,000 | 90 h |
  | 8 | 8x | 6,250,000 | 99 h |
  | 9 | 9x | 15,625,000 | 108.9 h |
  | 10 | 10x | 39,062,500 | 119.79 h |
  | 11 | 11x | 97,656,250 | 131.769 h |
  | 12 | 12x | 244,140,625 | 144.9459 h |
  | 13 | 13x | 610,351,563 | 159.44049 h |
  | 14 | 14x | 1,525,878,906 | 175.384539 h |
  | 15 | 15x | 3,814,697,266 | 192.922993 h |

  Research times are unchanged from 1.3.60.
- **Existing saves.** The `GAME_SPEED` level is kept, so a save keeps its level number but the speed that level unlocks follows the new table (for example an old L1 = 2x save is now L1 = 1.5x, and an old L15 = 16x save is now L15 = 15x). Save version moves to 13 so the stored speed-button choice is shifted to keep the same speed where it still exists (old 16x becomes 15x). Refunds of gapped legacy per-speed timers still use the old prices that were actually paid.

**1.3.62** (versionCode 66)

- **Minimal in-game pause menu.** Pausing a run now shows only the **PAUSED** title and two buttons: **Resume** (continues the run) and **Abandon Run** (ends the run and leaves the game screen, same as before). The Stats, Workshop, Research Bay, Research, Ancients, Diamond Perks, The Forge, Store and Settings buttons and the bottom progression tab bar are gone from the pause menu. The overlay uses a **translucent black scrim** (`#99000000`, ~60% opacity) so the live battlefield shows through, and the title + buttons sit **proportionally above center** via weighted spacers (top 0.32 / bottom 0.68) so every phone and tablet lands in the same relative spot. The in-run debug gesture (hold pause 2 s, then tap WAVE 5x) is unchanged. Built on 1.3.61.

**1.3.61** (versionCode 65)

- **New Assault upgrade: Firestorm Chance**, directly left of **Firestorm** on the same row. It sets the chance per shot to start a Firestorm burst: **+0.5% per level**, from 0.5% at L1 to **exactly 30% at the base cap L60**. Ember cost `150 x 1.20^L` and in-run Cash cost `70 x 1.22^L`, the same as Firestorm; gate wave 10. It reuses the save key of the old retired burst-chance line, so existing saves keep those levels (now worth +0.5% each).
- **Firestorm Chance Research** (Research Bay, Assault group): **200 levels**, **+0.1% per level**, **+20% at L200**. With the base Workshop cap of 30% the combined maximum trigger chance is **exactly 50%**. The research adds chance directly and does not raise the Workshop cap of 60. Old levels of this research line carry over.
- **Firestorm** now controls only the burst: length `2.0 + 0.1 l` s and speed `x2 + 0.02 l`, and its tile shows length and speed (for example `3.50s x2.30`). Firestorm no longer grants trigger chance, so with Firestorm Chance at L0 no bursts start. Burst speed now comes only from Firestorm; old burst-chance levels no longer add burst speed.
- The Assault tab now has 14 upgrades.

**1.3.60** (versionCode 64)

- **Game Speed research uses the new duration schedule, and a 15th level unlocks 16x.** Research Bay **Game Speed** now has 15 levels (L1 unlocks 2x ... L15 unlocks 16x; 1x is always free) and takes:

  | Level | Unlocks | Research time |
  |---:|---:|---|
  | 1 | 2x | 1 min |
  | 2 | 3x | 5 min |
  | 3 | 4x | 30 min |
  | 4 | 5x | 1 h |
  | 5 | 6x | 10 h |
  | 6 | 7x | 30 h |
  | 7 | 8x | 90 h (3d 18h) |
  | 8 | 9x | 99 h (4d 3h) |
  | 9 | 10x | 108.9 h (4d 12h 54m) |
  | 10 | 11x | 119.79 h (4d 23h 47m) |
  | 11 | 12x | 131.769 h (5d 11h 46m) |
  | 12 | 13x | 144.9459 h (6d 0h 57m) |
  | 13 | 14x | 159.44049 h (6d 15h 26m) |
  | 14 | 15x | 175.384539 h (7d 7h 23m) |
  | 15 | 16x | 192.922993 h (8d 0h 55m) |

  Level 6 is 3x level 5, level 7 is 3x level 6, and from level 8 each level is the previous level x1.1 (rounded to the millisecond). The Game Speed row now shows the next level's time in minutes / hours / days instead of days only. Ember costs for levels 1-14 are unchanged; the new level 15 (16x) costs 6,000,000,000 Ember, continuing the x2 step from 3,000,000,000. The `GAME_SPEED` save key is unchanged, so existing saves keep their Game Speed level.

**1.3.59** (versionCode 63)

- **Debug Reset All is now a true full wipe.** The Management Override **Reset All** returns the save to a brand-new account: Ember, Diamonds and Mithril to 0, every Workshop row, Ancient, The Forge, Research Bay and Mastery level, paid research slots, Diamond Perks, stages (selected stage and legacy unlock back to 1), best waves, claimed milestones, stats history, bulk-buy tiers, settings and debug flags. Stored pack entitlements (debug grants and the cached Play list) are cleared too, so the Ember Bonus drops back to a brand-new account's **x1.60** (Stage 1 has a built-in x1.6 reward multiplier; every other source is x1.00). A run playing in the background is stopped without banking. Stored packs actually bought on Google Play come back on the next Play restore.
- **Settings refresh fix.** After **Reset progress** in the main-menu Settings pop-up, the hub (Ember Bonus readout, currency pills, stage card) refreshes immediately instead of only after the pop-up closes, and any live or background run re-reads its Ember multiplier.
- **Debug currency buttons.** New **Get 10,000 Diamonds**, **Get 10,000 Mithril** and **Get 10,000 Ember** rows (button **Get**) in the Management Override menu, plus **Grant Ember** and **Grant Cash** rows that accept a typed amount, including scientific notation such as `1e15`. The old Grant Diamonds (+1,000) row is now Get 10,000 Diamonds.

**1.3.58** (versionCode 62)

- **Five dead Assault upgrades now work on a fresh save.** Chain Barrage, Firestorm, Ricochet, Echo Reach and Slagmelt used to wait on retired chance / per-hit lines that sit at level 0 on a fresh save, so buying them did nothing in combat. Each now carries its own trigger, and every substat rises at every level up to its Research Bay max:
  - **Chain Barrage**: chance a shot also hits extra targets, 10% at L1 rising linearly to 80% at L99; extra targets stay `1 + l` (+1 per level). Retired extra-target levels now **add** to the Chain Barrage count instead of taking the larger value, so no level is dead on old saves.
  - **Firestorm**: chance per shot to start a burst, 5% at L1 to 50% at L85; burst length stays `2.0 + 0.1 l` s; burst speed `x2 + 0.02 l`.
  - **Ricochet**: chance a hit jumps, 10% at L1 to 75% at L58; jumps stay `1 + l`. Retired jump counts add to the Ricochet count. *(Dec 26, 2026: capped at 65% chance and 10 jump targets; see below.)*
  - **Echo Reach**: adds its own jump chance, 5% at L1 to 40% at L110, so jumps happen even with Ricochet at L0; reach stays `0.35 + 0.01 l`.
  - **Slagmelt**: armor shred per hit, 2% at L1 to 20% at L120; max shred stays `2.0 l / 60`. Retired shred amounts add, so old saves no longer have dead early Slagmelt levels.
  - Own chances combine with any retired chance independently (`1 - (1 - a)(1 - b)`), so legacy saves keep their chances and every new level still adds. Tiles show chance plus value.
- **Chain Barrage Ember cost wall from level 10.** Levels 1-9 keep `150 x 1.22^L` (L1 150, L9 736 Ember). From level 10 each level costs the previous price x3 (L10 2,208; L20 about 130.4 million; L49 about 8.95e21; L99 about 6.42e45), finite up to L99. In-run Cash cost is unchanged.

**1.3.57** (versionCode 61)

- **Strike Rate now uses the Blaze curve.** Workshop **Strike Rate** climbs as `1 + 0.152·L` shots/s up to L125: L1 = **1.152/s**, L50 = 8.6/s, L100 = 16.2/s, and **exactly 20/s at L125**. Past L125 it follows `20·(L / 125)^p` with `p = ln(12.5) / ln(8) ≈ 1.2146`: L150 ≈ 24.96/s, L200 ≈ 35.40/s, L300 ≈ 57.92/s, L500 ≈ **107.7/s**, L1000 = **250/s**, L5000 ≈ **1,766/s**. It has **no max level** and keeps growing; the tile shows only `Lv n` and never turns gold or shows MAXED. Costs are unchanged, and so are the multipliers (Strike Rate lab ×1.9 at its max, Strike Rate Mastery ×1.3, Strike Rate Overdrive ×100). Values show 2 decimals.
- The pop-up description reads "Shots per second (about 1/s at L1, 20/s at L125, 250/s at L1000, then keeps growing with no max level)". The curve names are never shown to players.
- The gentler Steady curve (L500 ≈ 28.56/s, L1000 ≈ 31.67/s, L5000 ≈ 38.36/s) is kept in code and can still be picked with the "Strike Rate curve" row in the debug-build Management Override menu until the app restarts (not saved). Release builds always use Blaze.
- Built on 1.3.56 (Bellows Draw, half-height panels, Vault renames).

**1.3.56** (versionCode 60)

- **Bellows Draw research: bulk-buy multipliers are researched.** The in-run (Cash) upgrade bar's buy-amount chips **x10, x25, x50, x100 and Max** are no longer free: every run starts with **x1** only. A new **Core** group Research Bay line, **Bellows Draw** ("Unlock bigger buy multipliers during runs"), unlocks one tier per level: **L1 x10, L2 x25, L3 x50, L4 x100 and Max**. Locked chips are drawn dimmed with a small lock glyph and ignore taps. If a tab's remembered buy amount is a tier that is not researched yet, the run uses x1 (the remembered value is kept). The out-of-run **Workshop** buy-amount button (and The Forge / Ancients) is **not** gated and keeps every tier. Costs and times: L1 30 min / 5,000 Ember, L2 4 h / 50,000, L3 1 day / 250,000, L4 3 days / 1,000,000. Open from a fresh save (gate wave 0). Finish Now with Diamonds uses the usual `ceil(18,000 × (hours / 2,880)^0.83)`. The level is saved under the research key `BELLOWS_DRAW`; old saves start at level 0. Source: `core/BellowsDraw.kt`.

**1.3.55** (versionCode 59)

- **Half-height scrollable in-run upgrade panel.** During a run the ASSAULT / SHIELD / VAULT upgrade panel now takes **half the screen height** (was a short strip showing about 2.35 rows). The battlefield stays visible above it, and the tower and the boss health bar under the tower are unobstructed. The upgrade grid fills the panel and scrolls vertically with the same drag and fling; the first and last rows have a small inset, so at the top or bottom the end row and its border are fully visible, never clipped. A slimmer scrollbar on the right edge shows when the list overflows.
- **Tighter spacing.** In-run panel padding and gaps between upgrade cells drop from 6 dp to **3 dp**, and cells are **48 dp** tall (the minimum touch target). The Workshop menu tile grid uses **4 dp** gaps between tiles and rows (was 7 dp), 5 dp vertical tile padding (was 7 dp) and a 60 dp minimum tile height (was 70 dp), still above 48 dp. Level labels, colours and mechanics are unchanged. Code: GameView in game/GameView.kt, WorkshopGridUi in ui/WorkshopGridUi.kt.

**1.3.46** (versionCode 50)

Renames from the name audit. Apart from the D-Wave identifiers below, save keys and enum identifiers are unchanged, so saved games keep their levels. (1.3.45 is reserved for the boss octagon.)

- **Workshop tab 3 renamed:** LEDGER is now **VAULT** everywhere it is shown: the bottom bar, the Workshop and in-run pop-up title, the Research Bay group and the Mastery category.
- **14 upgrades renamed** (their Research Bay lines, and Mastery lines where they exist, follow the new names):
  - ASSAULT: Shred Armor is now **Slagmelt**; Crit Surge is now **Flashpoint**.
  - SHIELD: Absolute Defense is now **Emberplate**; Satellite Spin is now **Wisp Whirl**; Reconstruction is now **Phoenixwall**.
  - VAULT: Free Assault, Free Shield and Free Ledger are now **Spark Gift: Assault**, **Spark Gift: Shield** and **Spark Gift: Vault**; Interest Per Wave is now **Ember Yield**; Interest Cap is now **Yield Ceiling**; Parcel Chance is now **Ashdrop Chance**; Boss Parcel is now **Boss Ashdrop**; Wave Ember is now **Afterglow**; Wave Stipend is now **Stoker's Pay**.
- The stats screens call recovery parcels **ashdrops** ("Healed: ashdrops").
- **Enemy Degrade Chance renamed:** it is now **D-Wave**, with its Research Bay line **D-Wave Research** and Mastery **D-Wave Mastery**. The Kotlin identifiers were renamed too (`Upgrade.D_WAVE`, `ResearchProject.D_WAVE_EXT`, `Mastery.D_WAVE_MASTERY`), but the save keys stay `ENEMY_DEGRADE`, `ENEMY_DEGRADE_EXT` and `ENEMY_DEGRADE_MASTERY` through an explicit `saveKey`, so existing saves keep their levels. The mechanic is unchanged.
**1.3.45** (versionCode 49)

- **Boss is a hollow octagon.** The boss's hollow octagram (the {8/3} eight-pointed star) is replaced by a plain hollow **regular octagon** outline, with a flat edge toward the tower and nothing drawn inside. It keeps the same crimson colour, heavier line and four-pass shiny glow. Its size is unchanged from 1.3.44, about **0.66×** the tower radius, and its hit radius stays the same as the drawn outline. The boss health bar stays docked under the tower, exactly as before. The shape key stays SPIRAL; the stats name shown for the boss changes from "Octagram" to "Boss octagon" (the mid-rank mob already uses the name "Octagon"). The rare elite ("Octagon and star") is unchanged.
**1.3.44** (versionCode 48)

- **Compact mob sizes.** Every mob is smaller, sized by rank. The baseline is **42%** of the previous size: a medium common or mid-rank mob is now about **0.19×** the tower radius (was about 0.46×), and its LARGE size tier about 0.24×. The bigger higher-rank regulars shrink more the bigger they were: the six-point star to **40%**, nested pentagons and hexagons to **38%**, nonagon and decagon to **35%**, and the elite "Octagon and star" to **32%** of their old size. This compresses the size spread between ranks, so no regular mob, even LARGE, is bigger than about **0.30×** the tower radius (the LARGE elite was about 0.89×, now about 0.29×). The boss octagram is about **0.66×** the tower radius (was about 1.57×). Hit and collision radii, targeting reach and splash checks use the same radius as the drawing, so they stay consistent with the new visuals. Mob HP, damage and all other balance numbers are unchanged. The outline stroke is slightly thinner (1.6 dp, was 1.9 dp) so the smaller outlines stay crisp and hollow with the same 4-pass glow. Code: MobSize in core/MobBehavior.kt.

**1.3.43** (versionCode 47)

Seven finished feature branches combined into one release.

- **Strike curve (no cap).** Workshop **Strike** (formerly Damage) is `D(L) = 10 + 1.5·x + 9,999,985,011.5·(x / 9999)^4` for `L ≥ 1`, with `x = L − 1`. A fresh tower at Lv 0 has **8.5** damage per shot, still above a stage 1 wave-1 mob's 6 health. Anchors: L1 = **10** exactly, L100 ≈ 255, L1000 ≈ 998K, L5000 ≈ 625M, L10,000 = **10 billion** exactly. The old /200 divisor and the bent curve are gone. There is **no max level**: the same polynomial continues past L10,000 (L11,000 ≈ 14.6B, L20,000 ≈ 160B), and the relative gain per level keeps shrinking. Costs keep the existing curve up to L10,000 and then follow `cost(10,000) × (L / 10,000)^0.5`, so they stay finite at every Int level. Saved Strike levels above 10,000 are kept.
- **Health curve (no cap).** **Health** is a power curve: `120,000,000,000 × ((1 + 0.08101150350823116·L) / (1 + 0.08101150350823116·10,000))^3.017498264881374`, with L0 = **200** and L1 ≈ 253 (the same as the old curve). Samples: L100 ≈ 157K, L1000 ≈ 119M, L5000 ≈ 14.9B, L10,000 = **120 billion** exactly. There is **no max level**, and the old ×2 Research Bay step is gone. The curve keeps growing smoothly past L10,000 (L11,000 ≈ 160B, L20,000 ≈ 970B). Heal still follows Health.
- **Strike Rate (no cap).** Up to L1000, Strike Rate is unchanged: the larger of `1 + 0.039·L` and `1000^(L/1000)`, reaching **1000/s at L1000**. Past L1000 it continues as `1000 + 1000·ln(1000)·ln(L / 1000)`, which matches both the value and the slope at L1000. Samples: L5000 ≈ 12,118/s, L10,000 ≈ 16,906/s, L20,000 ≈ 21,694/s. There is no max level and no tower fire-rate ceiling (the old 1500/s cap is no longer applied), so research and Overdrive multiply on top without a limit. Costs past L11,000 grow by only ×1.00000001 per level, so they stay finite forever. Values of 10,000/s and above are shown in compact form. Batched fire uses 64-bit shot counts, and bursts above 4,096 shots use the expected crit multiplier, so the work per tick stays constant at extreme rates.
- **Emberplate (formerly Plating).** **Plating** is renamed **Emberplate** in the UI. The save key stays `PLATING`, so old saves keep their levels. Its Mastery and Research Bay lines are renamed to match ("Emberplate Mastery", "Emberplate Research"). Damage order on the tower: **Barrier %** (halved against piercing hits) applies first, then Emberplate subtracts a flat amount from every hit. The old rule that at least 10% of the hit always got through is gone: a hit no bigger than the block does **0** damage. It has **no level cap**. Dec 22, 2026: its base block follows The Tower's Defense Absolute value curve, 0.006% higher, through L5,000 (L1 0.505, L100 1,016, L1,000 538,753, L5,000 80,219,201). Past L5,000 it continues as a slow power ramp with the same slope, forever. Emberplate Research, Emberplate Mastery and The Forge still multiply on top of the base block. The Workshop Ember price keeps the earlier cheaper price through L40, then follows The Tower's Defense Absolute coin curve scaled so that L5,000 costs **78,597,346** Ember. The in-run Cash price follows The Tower's Defense Absolute cash curve, 0.006% cheaper, except L3-L114, which keep the earlier cheaper price. From L5,000 to L20,000 both costs follow a slow power ramp; after L20,000 they climb more steeply, ×1.001 per level, and far past any reachable level they rise slowly toward 10^307, so they stay finite at every level. Levels are kept up to a practical ceiling of `Int.MAX_VALUE − 1,000,000`. The Workshop tile shows the name **Emberplate**.
- **Top-only spawns.** Every mob and the boss enter just above the **top edge** (y = −0.06 of the field width) at a random x between 0.12 and 0.88, so even the boss is not clipped at the sides. Side and bottom spawns are removed. Ghost Garrison uses the same engine.
- **Hub redesign.** The main menu (hub) has a **sliding sidebar on the left edge**. A narrow tab on the edge opens it; tapping opens it and dragging right pulls it out under the finger. On release it snaps open or closed. A swipe left, a tap outside, the tab, or Back closes it. Sidebar entries: **Settings** (opens the existing Settings pop-up), **Leaderboards** and **Mail** ("coming soon" sheets) and **Workshop** (opens the Assault workshop). An **Ember bonus ring gauge** above the title shows the total Ember multiplier, with the ring split into its seven sources: Ember Gain, Packs, Ember Ledger, Ember Siphon, The Forge, the stage reward and Milestones. **Ember** and **Diamonds** are shown as two pills centred in the top row. Battle and the up/down stage selector are unchanged.
- **New Workshop layout.** ASSAULT, SHIELD and VAULT are now a scrolling two-column tile grid. Each tile shows the upgrade name and its level as **Lv 47** (no max denominator) on the left, and the current output stat over the Ember cost (with a small ember glyph) on the right. An upgrade that still has a cap and reaches it turns **gold** with **MAXED** and no cost. Black base, Ember Orange outlines, Warm Cream text.
- **Buy amount button** at the top right cycles x1, x10, x25, x50, x100 and MAX (remembered per tab, same save keys as before). Tiles show the cost of the whole amount; a buy takes the whole amount or nothing, and MAX buys as many levels as you can afford.
- **Tap a tile for details.** A Warm Cream pop-up over a dimmed backdrop shows the name, level, current value going to the next value, a one-line description, the cost, your balance and a **BUY** button (tap to buy, hold to repeat). Tapping a tile never buys on its own.
- **Four VAULT upgrades renamed:** Recovery Amount is now **Rekindle**, Max Recovery is now **Rekindle Cap**, Enemy Force Skip is now **Smokescreen**, Enemy Bulk Skip is now **Firebreak** (their Research Bay lines too). Save keys are unchanged, so existing levels carry over.
- **Two ASSAULT stats renamed:** Damage is now **Strike** and Range is now **Strike Distance** everywhere they are shown (Workshop tiles and pop-up, in-run shop, Research Bay lines such as Strike Research, Strike / Strike Distance Overdrive and Strike Mastery, and the Strike Multiplier Diamond Perk). Save keys are unchanged.
- **Level labels.** Every Workshop tile and its pop-up shows only the level number, for example `Lv 47`. Uncapped upgrades (Strike, Health, Strike Rate, Emberplate) never turn gold, and their in-run Cash buttons also show just `Lv n`. Capped upgrades turn gold with **MAXED** when they reach their cap.
- Ancients, The Forge and Research Bay keep their layouts.

Where older changelog entries and sections below describe the earlier curves, caps, spawn edges, hub or Workshop rows, this entry is the current behaviour.

**1.3.42** (versionCode 46)
- **Boss is a hollow octagram.** The boss's "Star and octagon" shape (an eight-point star around a concentric octagon) is replaced by a hollow **Octagram**: the {8/3} star polygon, eight line segments joining 8 points evenly spaced on a circle (each point to the one 3 steps ahead), stroked only, with nothing drawn inside. Same crimson colour, heavier line and four-pass shiny glow as before; size, facing, death pop and boss bar are unchanged. The rare elite ("Octagon and star") is unchanged.

**1.3.41** (versionCode 45)
- **Finish Now costs more on long timers.** The price is now `ceil(18,000 x (hours / 2,880)^0.83)` Diamonds of remaining time (min 1, 0 when nothing is left), so the 120-day Wave Tempo L150 capstone costs exactly **18,000 Diamonds**. Milestones: 5 min **4**, 1 h **25**, 1 d **339**, 3 d **843**, 7 d **1,703**, 15.5 d **3,293**, 30 d **5,696**, 60 d **10,126**, 90 d **14,177**, 120 d **18,000**. Strictly increasing, so it still falls smoothly as a timer ticks down. The pop-up, button and Diamond packs are unchanged.

**1.3.40** (versionCode 44)
- **Colour is back on the mobs, as shiny neon outlines.** Mobs are still hollow, razor-sharp mitred geometric outlines (same shapes and sizes), but every one of the 20 shapes now has its own vivid, fully saturated colour (`MobPalette`, full-brightness HSV, never muted or pastel), grouped by rank so a wave reads by danger: common lime to green, mid cyan to indigo, dangerous yellow to orange, boss-level violet to hot pink, the rare elite aqua-mint, the boss crimson red.
  - Each outline is drawn in four plain stroked passes (no blur filters, so it looks the same on every device): a wide soft outer glow (about 22% of the mob colour), a tighter mid glow (about 47%), the crisp saturated colour line, and a thin near-white specular hairline down its middle so the line itself looks shiny. A hit flashes the line white-hot. Death pops use the mob's colour.
- **Finish Now is a clean button; the Diamond cost is in a pop-up.** The button inside a researching Research Bay tile now just reads **Finish Now** and is always tappable (also from the slot rows). Tapping it opens a dark ember card with the research line and level step (`Wave Tempo · L149 → L150`, or "N levels queued"), the time remaining, **Cost: 7,436 Diamonds** and **Your Diamonds: 5,000**. With enough Diamonds the buttons are **Finish Now** (spend, complete, save) and **Cancel**; when short it adds **Need 2,436 more Diamonds** and the buttons are **Get Diamonds** (opens the Store, Diamond packs first) and **Cancel**. Opening the pop-up never spends anything.

**1.3.39** (versionCode 43)
- **Finish Now (Diamonds) inside every Research Bay tile.** While a line is researching, its tile shows a **Finish Now** button with the Diamond price underneath (two short lines so it never crops in the 3-column grid). Tap it to pay and complete the timer immediately (level up, slot freed, save persisted); with too few Diamonds the button is the dark unaffordable style, shows "Not enough Diamonds", and does nothing. The slot rows in the SLOTS list now read "Finish Now N Diamonds" too (same price). It replaces the old Diamond rush formula (4 x hours^0.95, capped at 750) with a transparent, uncapped one in `DiamondRush`.
  - **Price = ceil(10 x hours^0.83) Diamonds** of REMAINING time (min 1, 0 when nothing is left). Strictly increasing, so it falls smoothly as the timer ticks down. Milestones: 5 min **2**, 1 h **10**, 1 d **140**, 7 d **704**, 15.5 d **1,361**, 30 d **2,353**, 53 d **3,774**, 60 d **4,183**, 120 d (Wave Tempo L150) **7,436** (about one $100 pack). A batched timer (several levels queued by holding the button) is paid for as one timer.
- **Diamonds are the pay-to-win currency** (the balance, formatted 1,234, is in every screen's header, including the Store and the Research Bay). Five consumable **Diamond packs** in the Store (Play product ids): `gems_300` 300 Diamonds $5, `gems_750` 750 Diamonds $15, `gems_2100` 2,100 Diamonds $30, `gems_4000` 4,000 Diamonds $50, `gems_7500` 7,500 Diamonds $100 (the **default** pack, starred). Credited exactly once per purchase token (shared processed-token list, so no save change), persisted, then consumed. Lifetime stats gain "Diamonds bought". Debug builds have an offline "Test purchase" row per pack in the Debug menu.
- In Play Console create the five Diamond packs as **one-time** (consumable) products with those ids and prices ($5.00 / $15.00 / $30.00 / $50.00 / $100.00).

**1.3.38** (versionCode 42)
- **New Research Bay line: Wave Tempo (150 levels, Core tab, opens at best wave 10).** *(Historical: Wave Tempo now has 25 levels, runs from 4.00 s to 2.00 s and opens at Stage 1 Wave 100; see [Wave timing](#wave-timing-wave-tempo).)* It shortens every wave. At 1x a wave spawns its mobs over a spawn window and then waits up to an overtime window for the field to clear (it ends early once clear). Level 0 is the classic 16 s + 10 s, so **16-26 s per wave**.
  - **Levels 1-149:** a smooth straight line down to 10 s spawn + 5 s overtime (spawn = 16 − 6 × level / 149, overtime = 10 − 5 × level / 149), so **10-15 s per wave at level 149**.
  - **Level 150 capstone:** a full extra **2 s** off the spawn window (10 → 8 s) and 1 s off the overtime (5 → 4 s), landing on **8-12 s per wave**. Each normal level only trims about 0.04 s, so the capstone is worth about 50 levels in one step.
  - **Research time (before Mind of the Flame, which speeds it up like every other line):** level 1 takes 5 min and climbs smoothly to 2 days at level 100 (300 s × 576^((L−1)/99)); the last 50 levels ramp steeply from 2 days to **120 days for level 150 itself** (2 d × 60^((L−100)/50)). Roughly: L50 about 1 h 56 min, L125 about 15.5 days, L140 about 53 days, L150 120 days.
  - **Ember cost:** 500,000 at level 0 growing smoothly to about 5 billion for the last level.
  - The Research Bay row shows the current wave length and the next step (for example `16.0–26.0s` then `16.0–25.9s`) and always mentions the level 150 capstone (`−2 s` jump to `8.0–12.0s`).
  - Engine: `GameEngine` now reads the level at the start of each wave. `WAVE_SPAWN_SECONDS = 16f` and `WAVE_OVERTIME = 10f` stay as the level 0 baseline, so everything at level 0 behaves exactly as before.
- **Durations show days.** Research timers of a day or more now read `2d`, `1d 5h` or `120d` instead of `2880h 0m`.
- Tests: `WaveTempoTest` (timing at levels 0, 149 and 150, the duration curve and the last 50 levels growing faster, Research Speed, Ember cost, day formatting, and the engine using the shorter spawn window and overtime).

**1.3.37** (versionCode 41)
- **Boss health bar moved off the boss, under the tower.** The thin bar that floated above the boss is gone (damaged normal mobs keep their small bar). While a boss is alive, a slim bar is docked in the gap between the tower ring and the top edge of the upgrade panel: a dark ember track (`#2D1B0D`) with a crisp Ember Orange `#FF7A1A` border and fill, `BOSS` on the left and a Warm Cream `1.42M / 2.10M (68%)` readout on the right. It works with the upgrade panel open or collapsed (HIDE), never touches the tower ring or the buttons, and steps aside for the ancient cooldown pips. To make room the tower sits 0.015 of the screen width (about 5 dp) higher (`TOWER_Y_OFFSET` 0.11 to 0.125).
- **Mob count curve, wave 1 to wave 500.** `WaveRules.mobCount` now runs from 6 mobs on wave 1 up to 100 at wave 500 and beyond, rising fast early and gently later (wave 10 = 11, 25 = 16, 50 = 22, 100 = 34, 200 = 53, 350 = 78, 500+ = 100). Wave pacing is unchanged (16 s spawn window plus up to 10 s overtime). `GameEngine.MAX_MOBS` is now 100 (was 220): spawns, a pending boss and split children all respect it, so at most 100 mobs are ever alive. *(Historical: the live limit is now 301, with 500 as the absolute limit.)*
- **Instant Ember is a round projectile, not a line.** The straight tracer is replaced by a round glowing Ember Orange orb (gold for crits, cream for super crits) with a Warm Cream core and a soft glow. It comes into view about halfway along the tower-to-target path and flies in over 0.11 s with a short tapered wake (15% of the path), never a full line back to the tower.
- **Fix:** land mines no longer risk a `ConcurrentModificationException` when a mine blast kills a mob that lays a new mine (the loop now walks a snapshot).
- Tests: `MobCountCurveTest` (wave 1 = 6, wave 500 and 1000 = 100, monotonic, live mobs never above 100) *(now checks the 301 live limit)*, `BossBarRenderTest` (real pixels: bar under the tower, open and collapsed, none without a boss, none on the boss itself).

**1.3.36** (versionCode 40)
- **Mobs are now clean, sharp, organised geometry.** The 1.3.35 mobs read as doodles (thick rounded lines, hearts, crescents, pills, shields). Every mob is now a razor-sharp, symmetrical, straight-edged polygon drawn as a precise hollow outline in light gray `#C8CDD4` on black:
  - **Line:** 1.9 dp core stroke for a normal mob (boss 1.42x, about 2.7 dp) with **mitred** corners (miter limit 6), so every vertex is a crisp point instead of a blob. A faint wider halo of the same gray (2.3x the core width, 12% opacity, round joins so it never spikes) sits behind it; the inside stays black.
  - **Sizing and facing:** every shape is scaled so its farthest vertex sits exactly on the mob's hitbox radius, so every rank fills its size the same way. Mobs no longer spin; each one faces the tower, so darts, chevrons and stars point at it and a wave reads as one disciplined formation.
  - **20 shapes by rank** (the old hearts, crescents, pills, shields and curved rings are gone; still no circle, square, diamond or triangle):
    - Common: chamfered bar, trapezoid, parallelogram.
    - Mid: pentagon, hexagon, heptagon, octagon, elongated hexagon.
    - Dangerous: four-point star, six-point star, chevron, dart, chamfered cross.
    - Boss-level: nonagon, decagon, nested octagons, nested pentagons, nested hexagons.
    - Rare elite: octagon framing a four-point star. Boss: an eight-point star around a concentric octagon.
  - Same stats, tiers, ordinals and save keys as before (the enum names such as `ELLIPSE` and `SPIRAL` are unchanged); the Enemy Codex shows the new names. Tests: `MobTest`, `MobOutlinesTest` (straight edges, symmetry, consistent size, nested gaps, no banned basic shape, directional tips), `GrayMobRenderTest` (real pixels: hollow, only light gray, halo faint, any heading).

**1.3.35** (versionCode 39)
- **Mob outlines are a little less bold.** The user found the 3.7 dp mob lines in 1.3.33 "way too bold". Normal mobs are now stroked at 2.7 dp, and the boss at 1.45x that (about 3.9 dp) instead of 1.6x. Still slightly bolder than the old 2.2 dp lines. Hollow light-gray `#C8CDD4` outlines and the 20 ranked shapes are unchanged.

**1.3.34** (versionCode 38)
- **New colour theme: Ember Orange + Warm Cream on black.** The old navy / steel-blue / white look is gone. Base is near-black (`#070707` menus, pure `#000000` battlefield, `#121212` surfaces); the primary accent is Ember Orange `#FF7A1A` (titles, outlines, shots, health bar, tower-side mines) and the secondary is Warm Cream `#F6E7CC` (text, tower ring, orbs). Palette roles live in `core/MobVisuals.kt` (`Palette`) and are mirrored in `res/values/colors.xml`; the old `STEEL` / `CORAL` constants are now `LINE` / `EMBER`. The home gradient, settings gear, launcher icon (and its legacy PNGs, via `tools/render_icons.py`) and the PWA metadata in `public/` were recoloured to match. The custom bottom-nav icons are unchanged.
- **Workshop and in-run upgrade panel have their own tinted background.** The Workshop pop-up, standalone Workshop screen, Settings card and the in-run upgrade bar use a dark ember-brown (`#2F1B0C` / card `#3A210F` / bar `#2D1B0D`) instead of the neutral black, so they read as a different space from the menus.
- **Pressables light up when you can use them.** Every Lv button, bulk chip (x1 … Max), tab, tile button and HIDE in the Workshop, Settings, Research and the in-run battle panel is *lit* when affordable: a translucent Ember Orange fill (34%), a crisp `#FF7A1A` border and Warm Cream label. The selected tab / bulk chip is *active*: a stronger fill (62%) with a thicker border. A button you cannot afford (or that is maxed / locked) goes *dark*: near-black at 55%, a faint `#42413D` border and muted `#6F685C` text. It is still tappable and still shows its level; there is no extra alpha fade any more. HUD controls (speed, pause, stats) are outline-only.
- **Mobs are untouched:** all mobs and the boss are still hollow light-gray outlines (`Palette.MOB_GRAY`, `#C8CDD4`). The brief hit-flash now flashes Warm Cream instead of the old blue-white.
- Shots are ember orange (crits gold / cream). Tests: `ShopButtonsTest` now checks the dark look instead of a 0.6 alpha fade.

**1.3.33** (versionCode 37)
- **Every mob is a bold, hollow, light-gray outline with a simpler shape.** The 20 mob slots now use 20 distinct shapes from the approved 50-shape reference sheet, ordered by rank from simple to intricate. All are stroked only (never filled) in one light gray, `#C8CDD4`, on the black battlefield, with a line about 1.7x bolder than before (3.7 dp for a normal mob, 1.6x that for the boss). Per-mob colours, dashed / dotted / double-line / glow styles, pulsing opacity and inner shapes are gone; size tier and the slow spin stay. A hit still flashes the outline brighter.
  - Common: ellipse, pill, parallelogram (sheet 2, 37, 19).
  - Mid: pentagon, hexagon, trapezoid, double ring, crescent (12, 14, 20, 39, 36).
  - Dangerous: heptagon, shield, chevron, dart, plus cross (15, 26, 25, 23, 32). Chevron and dart point down at the tower.
  - Boss-level: nonagon, nested hexagons, five-point star, nested pentagons, heart (17, 41, 28, 42, 44).
  - Rare elite: ring around a square (40). Boss: a big eight-point star (31), replacing the old circle.
  - Circle, square, diamond and the triangles (sheet 1, 4, 8, 9, 10, 11) are never used for mobs; a unit test enforces it. Each mob keeps its stats, ordinal and save key (the enum names such as `ELLIPSE` and `SPIRAL` are unchanged); the Enemy Codex now shows the new shape names. Seeded runs are unchanged: the old colour / style rolls are still drawn from the random generator and thrown away. Tests: `MobTest`, `MobOutlinesTest`, `GrayMobRenderTest` (real pixel checks), `BannedTowerNamesTest`.

**1.3.32** (versionCode 36)
- **The in-run upgrade panel scrolls instead of paging.** The ‹ › (Next / Previous) buttons are gone from the Assault, Shield and Vault tabs during a run, along with the page state. Each tab is now one vertical list (3 cells per row) that you drag up and down with momentum; a sliver of the next row peeks out and a slim scrollbar on the right edge shows where you are. A tap on a cell still buys at the selected bulk tier (x1 / x5 / x10 / Max) and press-and-hold still auto-repeats, but a drag past the touch slop never buys anything, and touching a list that is still coasting just stops it. Switching tabs (or collapsing the panel) resets the list to the top. The three tab buttons now use the full width of the panel. Tests: `InRunScrollTest`.

**1.3.31** (versionCode 35)
- **True Damage is 1% per Workshop level** (50% at L50 from the Workshop alone). The Forge no longer multiplies it by the full global factor (up to ×150). For True Damage only, it applies `1 + ln(forge) / ln(Enhancement.maxMultiplier())`, which runs from ×1 (no The Forge) to exactly ×2 at a fully researched The Forge. L50 + max The Forge is exactly **100%**. Mid-game The Forge (L100, about ×9.57) is about ×1.45. The 100% clamp is unchanged. Other stats still use the full The Forge multiplier.
- **True Damage Research is retired** and hidden from the Research Bay (same treatment as Ember Gain Research). Completed research stays in the save with no Ember refund; an in-flight timer is dropped without a refund when the save loads. Extra Workshop levels from the Research Bay line no longer raise the cap, and the Workshop contribution is capped at 50% (L50), so old levels past 50 do nothing extra.

**1.3.30** (versionCode 34)
- **True Damage now scales across all 50 Workshop levels.** The base portion is `L / (50 × Enhancement.maxMultiplier())`, so Workshop L50 times a fully researched The Forge (currently ×150: cap level ×100 times The Forge research line ×1.50) is exactly **100%**. Mid-game The Forge used to clamp True Damage at 100% by about Workshop L10, wasting levels 11–50. The 100% clamp is unchanged. The shop shows enough decimals to read small values (0.013%, 0.67%, 6.4%). True Damage Research is unchanged: it still adds up to 60 extra Workshop levels, which only help before The Forge is fully researched (at max The Forge the clamp already hits at L50).

**1.3.29** (versionCode 33)
- **Stage card is a little narrower than the Battle button.** The card is 264 dp — 8 dp in from each side of the 280 dp Battle button — and both stay centered. On a narrow phone the button may shrink to fit, and the card stays 16 dp narrower than the button.

**1.3.28** (versionCode 32)
- **Home stage selector is centered.** The up/down stage arrows now sit in a horizontal row directly under the EMBERWATCH title (same outlined chevron buttons: up = next stage, down = previous, dimmed at the ends). The stage card is centered under the arrows, and the Battle button is centered under the card, so the stack lines up on narrow and wide phones.

**1.3.27** (versionCode 31)
- **Vault bottom-nav icon is the crimson-and-gold treasury** (option 9): crimson pediment and steps, gold columns, gold coin in the pediment, and a small coin stack on the steps. It replaces the old stroke-only pale-blue building.
- **Assault bottom-nav icon is minigun option 1**, the tilted right-facing rotary gun with gold rings and a muzzle flash, cropped out of its tile and dropped in as a transparent PNG in the density buckets. It replaces the previous vector minigun. Research Bay tiles still use letter monograms, and Workshop rows have no icon slot, so this graphic only appears on the Assault tab.
- Both new icons keep their own colors. The bottom bar is a custom `ImageView` row with no `itemIconTint`, so the other tabs are unchanged.

**1.3.26** (versionCode 30)
- **Workshop Strike is 200 times smaller from L1000 on**, via one constant (`Upgrade.DAMAGE_SCALE_DIVISOR`, currently 200; change it to 275 later if we want the full crit offset). A pure /200 at L0 would be 0.05 damage per shot, so the divisor eases linearly from 1 at L0 to 200 at L1000 (`DAMAGE_DIVISOR_BLEND_LEVEL`) and the curve stays strictly monotonic. L0 is still **10** (a stage 1 wave-1 mob has 6 health, so it is still one shot). L10 ≈ 13, L100 ≈ 34, L1000 ≈ 778, L5000 ≈ 18.8K, **L10,000 ≈ 50.1K** (100K with the Research Bay line). Research, The Forge, Overdrive, Mastery, crits and Ancients still multiply the resulting tower damage (orbs, Pulse, Charges, Burn and Ancient damage all follow `stats.damage`). **Health, Plating and enemy scaling are unchanged.** A fully researched tower has about **1.04 trillion damage per shot**. At 1,500 shots/s with average crit (×275) the stage 25 wave-20,000 boss takes about **14.5 seconds** (it was 20 seconds with no crit at the old damage, or 0.07 seconds with crit).

**1.3.25** (versionCode 29)
- **Each stage now starts just below where the previous one left off.** Wave 1 of stage N+1 is **85%** of stage N at its unlock wave, for both mob health and mob damage (stage 1 wave 100 is slightly harder than stage 2 wave 1, stage 2 wave 100 slightly harder than stage 3 wave 1, and so on through stage 25), and every stage's wave 1 is at least 2× the previous stage's wave 1. The stage steps are now computed from the unlock waves instead of a fixed ×3 / ×2.4: health ×2.79 per stage on stages 1–10, ×3.34 on 11–15, ×3.72 on 16–20 and ×5.14 on 21–24 (damage ×2.37 / ×2.77 / ×3.04 / ×4.03).
- **Enemy waves grow inside a stage.** Normal health is `6 × w^1.6087 × 1.0015147^(w−1)` (Stage 1 wave 20,000 baseline health ≈ 697 quintillion) and damage `4 × w^0.8946 × 1.0005916^(w−1)` (Stage 1 wave 20,000 baseline damage ≈ 3.86 billion) (later steepened from the 1.3.25 exponents 0.2577 / 0.2224). Stage 1 wave 1 is still 6 health. Inside a stage, wave 1 → 100 is ×1,917 health / ×65 damage, wave 1,000 is ×303,928 / ×872 and wave 20,000 is ×1.16 × 10^20 / ×965 million. Bosses keep their ×30 × (1 + w/100) health.

**1.3.24** (versionCode 28)
- **Workshop Strike tops out at about 10 million and Health at about 1 billion.** Both use a bent curve that matches the old one for early levels, then levels off: Damage `10 × (1 + 0.25L) × exp(ln1.012 × L / (1 + L/529))` (L10 ≈ 39, L100 ≈ 709, L1000 ≈ 156K, L5000 ≈ 3.8M, **L10,000 ≈ 10.0M**); Hull `200 × (1 + 0.25L) × exp(ln1.012 × L / (1 + L/680))` (L100 ≈ 14.7K, L1000 ≈ 6.3M, L5000 ≈ 316M, **L10,000 ≈ 995M**). Heal still follows Hull. Research (Ember Rounds / Hull Research ×3.4), Mastery (×2), Diamond perks (×101), Overdrive (×100) and The Forge (×150 with its research line) still multiply on top, and Ancients still multiply the resulting tower damage. A fully researched tower has about **1.04 trillion damage per shot** (1.3.26, after the /200 Damage divisor) and **20.5 quadrillion health**.
- **Strike, Health and Emberplate Research** now give ×2 over the Workshop max across their full 100 levels (1,000 extra levels, ×2^(extra/1000)).
- **Emberplate** (then called Plating) keeps its smooth shape, with the late kicker retuned to reach **10 billion at L10,000** (20 billion with the Research Bay line). Fully researched (Plating Mastery ×2, The Forge ×150) it blocks about **6 trillion** per hit.
- **Crits no longer scale with The Forge.** Fully researched normal crits are **×50** (Advanced Crit Factor is now ×1.026 per level) and super crits **×10** (Super Crits +0.035 factor per level; Flashpoint `1 + 0.0125L`, ×2 at L80). Both are clamped at those ceilings, so retired legacy crit levels cannot exceed them. Crit chance is unchanged.
- **Enemy scaling re-anchored for 25 stages (the wave curves and stage steps below were refined in 1.3.25).** Normal HP `6 × w^0.566 × 1.00002^(w−1)`, damage `4 × w^0.612 × 1.00002^(w−1)`; bosses have ×30 × (1 + w/100) HP (about ×6,000 at wave 20,000; was ×60), plus the unchanged 0.5 shield and ×25 damage. Each stage is **×3 HP and ×2.4 damage** over the one before. The Stage 25 wave 20,000 boss (~4.1 quintillion HP + 50% shield) takes a fully researched tower about **30,000 hits** (~20 s at 1,500 shots/s), not counting crits or Ancients. Stage 1 wave 1 is unchanged (6 HP mobs).
- **Stage unlocks:** clear wave **100** on stages 1–10, **200** on 11–15, **300** on 16–20 and **1,000** on 21–25 to open the next stage (was 500 / 600 / 650 / 750). Wave 20,000 stays every stage's final milestone; waves are endless after it.

**1.3.23** (versionCode 27)
- **25-stage enemy scaling, with wave 20,000 as every stage's final milestone.** Enemy HP is now `6 × (1 + 0.22(w−1)) × 1.00099^(w−1)` and damage `4 × (1 + 0.12(w−1)) × 1.00087^(w−1)` (the old 1.035 / 1.025 knee at wave 1,000 and the wave⁴ / wave³ terms are gone). Each stage multiplies enemy HP by **56×** and damage by **68×** over the one before (was 4× / 3×); speed is still ×1.03 per stage. Planned stages: **25**. At wave 20,000 a Stage 25 boss has about 1e59 HP and 1e56 damage (the matching maxed player is Damage/Hull L10,000), and a Stage 5 boss about 1e24 HP (was about 1e31). Stage 1 is much easier than before (wave 1,000 now needs roughly Damage L174 instead of about L2,700).
- **Wave 20,000 is the final milestone on every stage, not a cap.** Every stage's milestones still end at wave 20,000 (the last completes the stage's Diamond/Ember/bonus rewards). Waves keep going with no limit afterwards. The formulas have no cap and are clamped to a finite double, so endless runs stay stable past wave 700,000. A single Rift Leap still lands on the milestone wave rather than jumping over it; after it, leaps work normally again.
- Mithril milestone waves (10 … 10,000) are unchanged. Saves keep their claimed-milestone count, so players who already finished Stage 1 at wave 10,000 stay complete.

**1.3.22** (versionCode 26)
- **Mind of the Flame** is the new name for the Core research line previously shown as Lab Speed / Research Speed. The Research Bay tile short name is **Mind**. The save key (`RESEARCH_SPEED`) is unchanged.

**1.3.21** (versionCode 25)
- **Research Bay is a sixth bottom-bar tab.** The home screen and pause overlay no longer have a separate RESEARCH BAY text button. The bar is now ASSAULT, SHIELD, VAULT, ANCIENTS, FORGE, RESEARCH (The Forge tab keeps its `ENHANCEMENTS` enum key and "THE FORGE" label). Icons and labels are slightly tighter so all six tabs still fit a 360dp phone. The Research icon is a cropped, transparent lab-tower mark (`ic_nav_research`) taken from the stone tower with the glowing fire dome — no rounded-square card backdrop, so it sits with the steel line-art tabs.
- **Buy-amount chips are gone from the Bay.** Workshop, Ancients, and The Forge still have x1/x10/x25/x50/x100/Max. Research always queues one level per tap (`BulkTier.X1`). Hold-to-repeat is unchanged (one level per tick, 50/s after 250 ms).
- **Grouped icon tiles replace the Main / Assault / Shield / Vault toggle tabs.** Everything is on one vertically scrollable page, all groups open at once (nothing collapses). Each project is a tappable tile (monogram icon, short name, Lv N/max or MAX). Search still filters the list and hides empty groups. The intro paragraph and the decorative “All research” label are gone; the header, Search, slots, and groups stay. Workshop Research Bay tiles follow each upgrade’s workshop tab automatically (`WorkshopLabs.PROJECTS`), so a new upgrade shows up in the matching Bay group when it is added. Locked lines still appear with their unlock condition. Workshop shop screens are unchanged.
- **Former MAIN lines were redistributed.** Assault also has Ember Rounds, Rapid Breech, Instant Ember, Projectile Velocity, and the Assault Overdrives. Shield also has Health Research and the Shield Overdrives. Vault also has Starting Cash, Ember Ledger, Ember Siphon, and the Vault Overdrives. **Core** holds the leftovers: Game Speed, Mind of the Flame, Research Discount, Boss Frequency, Auto Restart, Chrono Leap, Rift Odds, Ghost Garrison, and Watchfire Convergence. The Forge stays its own nav tab, and the Bay now also has an **The Forge** group for every Enhancement-tab upgrade (today: The Forge Research, 100 levels, +0.5% The Forge multiplier per level, ×1.50 at max). Future The Forge upgrades get a tile automatically via `ForgeLabs.PROJECTS`.
- **Retired The Tower names are gone from the Research Bay and the rest of the UI.** Retired Workshop Research Bay lines (including Chain Barrage, Firestorm, Ricochet, Slagmelt, Crit Chance, Crit Factor, and Super Crit) are hidden from the Bay and every other visible list; save keys stay for compatibility. Instant Ember is the name used for the instant-hit shots line (short name Instant). Chain Barrage, Firestorm, Ricochet / Echo Reach, and Slagmelt are the live names everywhere, including stats and damage labels. The Bay shows exactly one Slagmelt tile.
- **Free Assault, Free Shield, and Free Vault now cap at 80% in the Workshop** (1.6% per level over the existing 50 levels). Their Research Bay lines add up to +15% more (0.5% per research level over 30 levels). The live in-run chance is workshop + research, clamped at 95%, and still applies to every upgradable in-run purchase in that category.
- **Type is one weight step heavier everywhere.** Menu, workshop, Research Bay, dialogs, settings, and bottom-bar labels use Medium for body text (Regular → Medium), set centrally via `Fonts` and the app theme so new screens inherit it. Titles stay Bold so they do not slim down. The in-run HUD, upgrade rows, buttons, labels, and pop-ups sit one step heavier still (body SemiBold, titles Bold) with a hairline canvas stroke so small readouts stay clear without going chunky.
- **Home stage card slides vertically.** Next/Previous use an up/down arrow column on the right of the card (tags `stageUp` / `stageDown` unchanged, 48dp drawn chevrons, ScrollView no longer steals the tap). The 250 ms whole-card animation is up/down instead of left/right. The card, sigil, and arrow boxes are hollow — transparent fills with orange (or steel, when locked) outlines only. Stage 1 has no orange fill.

**1.3.20** (versionCode 24)
- **Hollow tower, a little lower.** The watchtower is drawn as a steel ring (outline only, no fill) on the battlefield. Its centre sits at `worldH - 0.11` (was `worldH - 0.16`), so the full ring plus a small gap stays visible above the in-run upgrade bar on a 360dp phone, including when the bar is collapsed to HIDE. Spawn rules (never below the vertical midline) and Range math (L0 = `0.25 × worldH`) are unchanged.
- **Workshop Strike is the 1.3.19 formula at every level**, including Research Bay levels past 10,000: `10*(1+0.25L)*1.012^L` (≈1.60e56 at L10,000). The mid-game Damage tier curve from earlier in 1.3.20 was removed. In-run Cash Damage uses the same `Upgrade.value` (total workshop + run level).
- **Health is 20× Strike through L9990.** `health(L) = 20 × damage(L)` for L ≤ 9990, with the same live Strike formula (`10*(1+0.25L)*1.012^L`). L0 is 200, L100 ≈ 17,140, L1000 ≈ 7.61e9, L5000 ≈ 2e31, L9990 ≈ 2.83e57. L9991–L10000 then apply cumulative jumps of ×(1+0.1j) for j=1..10 on top of 20× Damage(9990), so L10,000 ≈ 1.90e59. The old `WorkshopGrowth` health table and `HULL_CURVE_SCALE` are retired. Research Bay levels past 10,000 keep the last-ten spike and then follow Damage's growth (monotonic and finite). In-run Cash Health uses the same `Upgrade.value`. Number formatting already handles these magnitudes (`aa`…`zz`, then scientific). Stacked max stats stay well below `1e308`, so no overflow clamp was added.
- **Ancients were renamed** (display names only; enum names and save keys are unchanged so existing saves load). Golden Tower → Gilded Flame; Black Hole → Ember Vortex; Death Wave → Inferno Ring; Lighthouse → Watchfire; Chrono Field → Ashfall; Chain Lightning → Firechain; Poison Swamp → Magma Pool. Plus variants, in-run pip abbreviations, stats-report rows, and docs use the new names. Later, Gilded Flame was renamed **Ember Tower** (Plus: **Ember Tower+**; in-run pip: Tower; stats-report row: Ember Tower), and its first stat label **Multiplier** became **Ember Multiplier** (x2 → x15, unchanged). Enum names and save keys are still unchanged.
- **Smart Missiles and Inner Land Mines were retired.** They are hidden from gameplay, the Ancients tab, research, mastery, and stats. Their enum and save keys remain so old saves load. A one-time v12 migration refunds every Mithril spent unlocking, upgrading, or buying Plus for them (idempotent). The workshop Charges upgrade (the non-Ancient mines) is unchanged.
- **Watchfire is a sweeping light, not damage beams.** One light comes with the unlock; up to three more can be bought with Mithril (rising cost: 100, 250, 625) for a cap of 4, shown as `Lights 1 / 4`. Each light is its own cone that slowly sweeps at a different speed. Cone width is the Angle stat (30° → 120°). Enemies in a light take the shared Damage multiplier (×1.5 → ×5, geometric) from **all** sources (tower shots and other Ancients). Overlapping cones stack multiplicatively (an enemy in *k* lights takes mult^k). Watchfire+ makes each cone 30° wider (capped at 360°).
- **Watchfire Convergence** is a new 1-level Research Bay project (8 million Ember, 48 hours, Core group). It is gated on best wave 80 **and** owning all 4 Watchfires. When complete, every light covers the entire field, so 4 lights at max Damage multiply every enemy by 5⁴ = 625.
- **Magma Pool is lava, not poison.** The zone still ticks damage every 0.5 s; it is drawn in orange/red lava colours, and its description talks about lava and burn. Magma Pool+ still slows enemies in the pool by 30%.
- **Home stack sits slightly above centre.** The title, stage card, Battle button and Research Bay button move down as a group so they rest a little above the vertical centre of the screen (the bottom tab bar stays put). The stack shrinks its spacer on short phones so nothing overlaps a 360×800dp layout.
- **Stage card slides.** Next/previous steps the whole stage card (sigil, name, multiplier, best wave, milestones) horizontally in 250 ms. Locked stages can still be stepped to; Battle stays disabled on them.
- **Best wave is just the count** (`Best wave N`), with no `/ 10000` cap. Tapping Milestones opens a full-screen scrollable ledger of that stage's Ember/Diamond and Mithril milestones (claimed, locked, or Claim when something is due), with a close control and Android back. The old compact dialog is gone.

**1.3.19** (versionCode 23)
- **No "Not enough Cash" toast on the in-run upgrade bar.** Tapping or holding an unaffordable Cash upgrade on any of the three in-run tabs (ASSAULT, SHIELD, VAULT) does nothing silently: the button stays faded and still shows `Lv N / max`. Workshop, Research Bay, Mastery, and the pause-overlay Ember/Mithril panels (ANCIENTS, FORGE) are unchanged and still toast when you cannot afford a buy.
- **Spawns only from the top half.** Enemies and bosses spawn on the perimeter just outside the field, but never below the vertical midline (halfway down the screen). About 72% of spawns come from the top edge; the rest come from the left or right edge between the top and the midline. They still charge the tower in a straight line. Ghost Garrison uses the same engine, so the same rule applies. Split children still appear at the parent. *(Superseded: all mobs and bosses now spawn from the top edge only; see the combined-features section above.)*
- **Shorter base Strike Distance, no range ring.** At Strike Distance L0 the tower's attack radius is a quarter of the field height (`0.25 × worldH`, 0.525 on the default field) so it reaches about halfway toward the top from mid-field. Each workshop, in-run and Overdrive Range increase grows the radius; workshop L90 covers the full field height and reaches the top spawn edge. The tower only targets and hits enemies inside that radius; projectiles die when they pass it. There is no range circle or ring. Melee contact damage still applies only on touch.
- **In-run press-and-hold is 60 buys/s.** Holding an in-run Cash upgrade (any of ASSAULT, SHIELD, VAULT) still waits 250 ms, then auto-buys at 60 per second with no ramp. Workshop, Research Bay, Mastery, and the pause-overlay Ember/Mithril panels stay at 50 buys/s (every 20 ms).
- **Buy-multiplier chips on the in-run top bar.** The same x1 / x10 / x25 / x50 / x100 / Max set as the workshop bulk-buy selector sits on the HIDE / UPGRADES row, compact enough for a phone. A tap or hold-repeat buys that many in-run levels of the current tab (capped by cash and the line's max). Buttons still show only `Lv N / max`. The choice is remembered per tab, same keys as the workshop.
- **Slagmelt no longer stops at 200%.** The old 2.0 Slagmelt ceiling constant was removed from the displayed value, from the tower's Slagmelt max, and from combat (which uses that same max). Each level through L60 and Research Bay levels keeps adding `2.0/60` before The Forge/research, so the number keeps rising. The per-hit increment cap (+20%/hit) is unchanged. The retired Slagmelt row's own secondary display may still mention the old total cap; it is hidden from the shop.
- **Splash no longer stops at 100%.** The `EnhancementCaps.SPLASH_CHANCE` and `SPLASH_PORTION` (both 1.0) ceilings were removed from the displayed chance and damage portion, and from `TowerStats`. Every level through L60 and Research Bay levels keeps adding at the same per-level rate (`0.5/60` chance, `0.25/60` portion) before The Forge/research. A portion above 100% deals more than the originating hit's damage to nearby enemies. There was no separate GameEngine fraction clamp.
- **Chain Barrage to L49 (50 targets).** Workshop and in-run max is 49 (was 8); the value is still `1 + L`, so L49 is 50 extra Chain Barrage targets. Nothing else clamped the target count (the extra-target count, the batched hitscan path, enhancements — Chain Barrage does not scale with The Forge). Cost: in-run Cash stays `70 × 1.24^L`. Workshop Ember stays `150 × 1.22^L` through the price of L30; from L31 to L49 each Ember price is the previous level's Ember cost × 1.5, continuous from the L30 price (bulk-buy and hold use the same `emberCost`).

**1.3.18** (versionCode 22)
- **Ember Gain to 1,000 levels, hard cap.** The VAULT workshop row and the in-run Cash purchase (same `Upgrade.BOUNTY_GAIN` definition) now cap at **exactly 1,000**, with multiplier `max(1 + 0.03·L, 100^(L/1000))` — the linear floor means no existing level is weaker than 1.3.17 — reaching **exactly ×100 at L1000**. Existing saves keep their levels (any workshop level above 1,000 is clamped to 1,000 on load) and can buy onward up to the cap. Ember Gain Overdrive research and stage reward multipliers still stack on top as before. The Ember Gain Research lab is retired (hidden from the Research Bay, enum key kept): already-researched levels are ignored and cannot raise the cap, and an in-flight timer is dropped, with no Ember refund. Other upgrades' Research Bay lines are unchanged.

  | L1 | L100 | L250 | L500 | L750 | L1000 |
  |---:|-----:|-----:|-----:|-----:|------:|
  | ×1.03 | ×4 | ×8.50 | ×16 | ×31.6 | ×100 |

  Costs stay `100 × 1.16^L` Ember and `50 × 1.20^L` Cash exactly through L200 (every level that was already purchasable with a full Ember Gain Research), then soften to ×1.05 / ×1.06 per level so L1000 stays finite and reachable.

**1.3.17** (versionCode 21)
- **Decluttered upgrade rows.** On every Workshop and in-run Cash bar row, and on ANCIENTS and The Forge, a row shows only the name, the current value, and the `Lv N / max` button (for example `Damage` + `57`, `Strike Rate` + `89.74/s`, `Range` + `1.20`). Descriptions, cap notes, enhancement `×1.30 =` breakdowns and the old stat-summary / explanation paragraphs are gone. The panel header still shows the Ember (or Mithril / The Forge) balance.
- **Ricochet's bounce chance and Super Crit retired from the ASSAULT shop.** Ricochet, Echo Reach and Flashpoint were already in the tab (bounce count, bounce range, and super-crit multiplier). The bounce *chance* line and Super Crit (super-crit *chance*) are now retired like Crit Chance: hidden from the Workshop, pause overlay and in-run Cash bar; enum keys and existing save levels still apply; no levels were transferred. Research Bay lines are unchanged.

- **Management Override unlocks are real toggles.** Every Unlock row (all stages, Research tab, Instant Ember, all game speeds, each Ancient, all Ancients, all Ancient Plus, all research slots) shows a locked padlock and `Unlock <thing>` when that thing is off, and an open padlock and coral `Lock <thing>` when it is on. The label updates on press and is read from the save every time the menu opens, so it survives closing the menu and restarting the app. Locking reverts that unlock cleanly (cancels a running Instant Ember timer, drops paid research slots and their work, clears Plus when locking Ancients, returns Game Speed to 1x, drops the debug stage grant). Preview: `emberwatch-previews/1.3.17_dev_menu.png`.
- **Research Bay buttons match every other upgrade.** Line buttons show only `Lv N / max` (or `MAX`): no `+N`, no Ember cost. A tap or hold still spends Ember and starts or extends the line's timer at the selected bulk tier. An unaffordable button is faded but tappable, with a "Not enough Ember" toast. Locked lines (below their wave gate) show `Lv N / max` dimmed, with `Unlocks at best wave N` in the row. The row description keeps the research time (`Next: 14m 24s`, or the running timer) and drops the cost. The title no longer repeats `Lv 0/1000` next to the button. The same button format applies to Research-tab (Mastery) lines. Preview: `emberwatch-previews/1.3.17_research.png`.

**1.3.16** (versionCode 20)
- **Enhancements is now FORGE** everywhere the player sees it: the fifth bottom tab (home and pause overlay), the panel title, the `The Forge Lv N` header, the pause-menu item, the Stats panel labels and the research hints. Internal names (`NavTab.ENHANCEMENTS`, `BulkPanel.ENHANCEMENTS`, `save.enhancement`, `Enhancement.*`) are unchanged, so saves and bulk-tier settings carry over. The label (10 letters, shorter than ENHANCEMENTS) auto-shrinks to fit its tab.
- **Radial battlefield.** The field is plain black (`#000000`): no grid, no drawn lane or path line. The tower is a plain filled circle with a thin outline ring (no barrels or decor). Every enemy, boss included, spawns at a random point on a rectangle just outside the field (never closer than 0.45 field-widths to the tower) and **charges the tower in a straight line**, respecting speed, slows and Repulse knockback (knockback now pushes radially away from the tower). Nothing depends on a path any more: tests scramble the stored spawn coordinates and the charge is unchanged.
- **Contact damage.** On circle-to-circle contact a melee enemy hits the tower with its normal damage (first hit 0.2 s after touching, then every **1 s**; bosses every **1.5 s**) through the existing `hurtTower`, so Barrier, Plating, Counterfire, Fortification and Last Stand all still apply. Enemies are **not** kamikaze: they keep hitting while they touch. Ranged enemies stop 0.5 field-widths from the tower and shoot. With Fortification up it is a ring around the tower (enemies stop at it and it absorbs first); enemy shots hit the ring.
- **Adapted features.** Inferno Ring is an expanding ring centred on the tower; Ember Vortex / Magma Pool act on the enemy nearest the tower; targeting, shots, missiles and Watchfire originate at the tower centre and pick the nearest enemy; enemy shots leave play when out of bounds.
- **ConcurrentModificationException fix (real).** `kill()` appends split children to `mobs` while `updateMobs`, the shot-hit scan, the splash loop in `hit()` and the orb loop were iterating it. Those loops now iterate a snapshot; a regression test (Splash plus splitting mobs) covers it.
- **Upgrade buttons.** Every upgrade row (Workshop and in-run, all five tabs) shows only `Lv N / max` (or `MAX`): no cost, no `+N`, no `current → next` line; the description shows just the current value (for example `Damage 13`). A tap buys at the selected bulk tier and spends the currency; an unaffordable button is faded but tappable with a "Not enough …" toast. The in-run (Cash) bar is the three canvas tabs ASSAULT / SHIELD / VAULT, modelled by `core/RunShop.kt`; the pause-overlay FORGE / ANCIENTS panels are Ember / Mithril rows that already used `Lv N / max` since 1.3.13.
- **Press-and-hold auto-repeat** on upgrade buttons: hold for **250 ms**, then one buy every **20 ms (50 per second)** with no ramp-up, each at the selected bulk tier. It stops when the line is maxed, you cannot afford the next step ("Not enough …" once, not per tick), you lift your finger, or you drag off the button. Only the held row is redrawn per tick (the panel is rebuilt once when you let go); a light haptic tick fires every 10th buy. A quick tap still buys exactly once. Surfaces: Workshop rows (ASSAULT / SHIELD / VAULT), the in-run Cash bar, ANCIENTS stat rows, FORGE, **Research Bay lines** and Diamond Perks. One-shot buttons (unlock an Ancient, Ancient Plus, a research slot, rush, toggles) and timed Mastery research are tap-only. Source: `core/HoldRepeat.kt` (state machine, fake-clock tested) and `ui/Hold.kt` (touch glue).
- **Strike Rate to 1000 shots/s.** Strike Rate is `max(1 + 0.039·L, 1000^(L/1000))` (the linear floor means no early level got weaker), reaching **1000/s at L1000**:

  | L1 | L100 | L250 | L500 | L750 | L1000 |
  |---:|-----:|-----:|-----:|-----:|------:|
  | 1.04/s | 4.9/s | 10.75/s | 31.6/s | 177.8/s | 1000/s |

  The tower ceiling (research, Strike Rate Research, Overdrive) is 1500/s. The in-run Cash Strike Rate goes through the same resolver, so there is no separate cap. **Shot batching:** above 60 shots/s the tower accumulates fractional shots per tick and fires `k = floor(accum)` as hitscan with **no projectile objects**: crits are rolled per shot with no allocation, each target takes only the shots it needs to die (overkill moves on to the next), and bounce, chain, splash, Chain Barrage, Firestorm, knockback and Slagmelt procs scale with the shots fired. It is drawn as a continuous jittering tracer with a muzzle flash. At or below 60/s the old per-shot projectiles are unchanged. Because the batched path allocates nothing, no object pool was needed. Perf test: 10,000 ticks at 1000 shots/s with 200 enemies runs in about 1.2 s and dealt DPS matches `1000 × per-shot damage` within 3%.
- **Research Bay is never empty.** Every non-retired line is always listed on its tab: open lines first (Overdrive lines on top of ASSAULT / SHIELD / VAULT), then locked lines with `Unlocks at best wave N (your best: M)` and their current level. The tab strip is first and the slots are compact (one row per unlocked slot, the next slot to buy is at the bottom), so lines are on screen as soon as the Bay opens. A button you cannot afford shows the next level's cost, faded but tappable ("Not enough Ember"). The RESEARCH BAY button is on the Home screen and on the pause overlay. A research level that completes mid-run now updates the live run (checked every 5 s and while the Bay is open).
- **Bulk and hold now join a running line.** Tapping or holding a line that is already researching appends levels to that batch: Ember is paid up front for the new levels and the single timer's end moves back by their summed time (`ResearchBay.addLevels`).
- **Overdrive research: nine lines, always open (no gate).** ASSAULT: Strike, Strike Rate, Strike Distance. SHIELD: Health, Heal, Barrier. VAULT: Ember Gain, Tribute, Interest Per Wave. 1,000 levels each; the multiplier is `100^(L/1000)` (about ×1.0046 per level), **exactly ×100 at L1000**. The level counts only when its timer completes, then it applies at once to the live stat in runs and out, multiplying with Workshop levels, in-run levels and every other source. Existing caps still clamp the result: Barrier 90%, Interest 10%, Heal's 2.8% of max health/s ceiling, and Strike Distance stops growing at 4.0 (the field diagonal is about 2.3). Health Overdrive also scales Fortification (it is a multiple of max health). Percent stats that start at 0 (Barrier, Interest) need at least one Workshop level for the multiplier to show. See [Overdrive research](#overdrive-research-1316).
- Version 1.3.16 (code 20). Preview renders in `emberwatch-previews/`: `1.3.16_battle.png`, `1.3.16_inrun_assault.png`, `1.3.16_research_fresh.png`, `1.3.16_home.png`, `1.3.16_pause.png`.

**1.3.15**
- **ASSAULT nav icon** is now a rotary **minigun** (Gatling-style: six barrels, front and rear clamps, motor housing, ammo feed, spade grips, optional muzzle flash) in the same steel/gold palette as the other tab icons. The 1.3.11 belt-fed light machine gun is retired.
- **Bottom tab bar is edge-to-edge** on the home screen and the in-run pause overlay: the bar background spans the full screen width; tab content still respects display cutouts and system insets.
- **Debug Reset All** (debug builds only, Management Override, DANGER section at the top): a coral confirm button that resets every ASSAULT / SHIELD / VAULT workshop row, locks all Ancients and clears their stats and Plus upgrades, sets The Forge and every Research Bay line to 0, cancels in-progress research (no Ember refund), and returns Auto Restart, Chrono Leap, Rift Odds and Ghost Garrison toggles to their defaults (`autoRestart` and `backgroundPlay` default ON). Game Speed research is 0, so `speedIndex` is also reset to 0. Ember, Diamonds, Mithril, stage unlocks and best waves, history, settings such as bulk-buy tiers, diamond perks, Mastery, paid research slots (no refund) and debug flags are kept. If a Ghost Garrison run is parked, it is reclaimed and settled as abandoned first. Settings → Reset progress (which also wipes currencies and waves) is unchanged.
- **Home screen cleanup.** The tagline ("Keep the ember lit. The shapes never stop.") and the global Best wave / Ember / Diamonds / Mithril / Ember multiplier line under the title are gone. The stage picker, Battle, Research Bay, gear and bottom bar stay.
- **Stage reward multipliers** replace the old Ember curve (`bountyMult = 2.2^(n−1)` = ×1.0, ×2.2, ×4.84, ×10.648, ×23.4256) with a single table in `StageDefinitions.REWARD_MULTIPLIER`: **Stage 1 ×1.6, Stage 2 ×2.9, Stage 3 ×4.1, Stage 4 ×5.8, Stage 5 ×7.9**. The multiplier still stacks on top of shop Ember Gain (including the in-run cash purchase), packs, research, The Forge and milestone bonuses. A **Reward multiplier ×N.N** line sits under the stage name in the picker, including on locked stages (dimmed with the title). The old "Ember x…" copy is dropped from the stage info line (unlock condition / best wave / HP stay).

**1.3.14**
- **Ghost Garrison** (new Research Bay line, MAIN tab, gate wave 12, 5 levels): the run no longer pauses when you leave the app (home button, app switch, screen off). The game hands the live run to a foreground service that keeps stepping the *same* engine at a fixed 1/60 s timestep with rendering off; coming back re-attaches the view to the live run. Level 1 allows 30 min away, level 2 2 h, level 3 6 h, level 4 12 h, level 5 no limit; when the time away runs out the run pauses (nothing is lost) and the notification says so. A **Background play ON/OFF** toggle (save key `backgroundPlay`, default ON once unlocked) is in Settings and on the research row. Locked or switched off, leaving the app behaves exactly as before. Works with **Auto Restart**: a tower that falls while you are away is settled (rewards, History, lifetime stats), the Auto Restart countdown runs and the next run starts on the same stage in the background. Android shows an ongoing "Emberwatch is running" notification (stage, wave, time left; tap to return) the whole time. New permissions: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS` (asked once on Android 13+), `WAKE_LOCK`. See [Ghost Garrison](#ghost-garrison-background-play) and the Play Console note under [Publishing](#publishing-on-google-play-console).

**1.3.13**
- **Fix: blank, dead shop buttons.** On ASSAULT, SHIELD, VAULT, ANCIENTS and FORGE (home bottom bar and the in-run pause overlay), 1.3.12 showed a faint, disabled "—" (or "Unlock") on every row you could not afford yet, so most rows looked empty and could not be tapped. Cause: the button label and the enabled state were both derived from "can I afford at least one level?", and 1.3.12 had also dropped the cost text that used to fill the button.
- **Every shop row now has a tappable button showing its level.** The button reads the row's current level counting up toward its max: `Lv 12 / 50`, or `MAX` when full (The Forge: `Lv N / 1000`; a locked Ancient or an unbought Ancient Plus: `Lv 0 / 1`). It never shows a cost or the bulk amount; tapping buys at the selected x1 / x10 / x25 / x50 / x100 / Max tier and deducts Ember (or Mithril) automatically. If you cannot afford it the button is only dimmed, stays readable and tappable (a short "Not enough Ember / Mithril" toast shows). The row title no longer repeats the level. Research rows are unchanged (they still show cost and time).
- Tests: `ShopButtonsTest` checks every row in all five tabs, on the home bar and in the pause overlay, at 0 Ember, low Ember, rich, every bulk tier, maxed and fully unlocked Ancients: label not blank, shows the level, no cost, tappable unless maxed.

**1.3.12**
- **ASSAULT shop.** Crit Chance, Crit Factor, the older extra-target, burst-duration and armor-shred lines are retired from the Workshop shop (home-screen and in-run pause panels, the Workshop screen, and the in-run upgrade bar). They are not old-name duplicates: each still drives a real combat mechanic, and existing save levels keep applying. New buys of those five are no longer offered. **Attack Speed** is renamed **Strike Rate** everywhere it is shown (enum key unchanged). The bounce chance line and Super Crit stayed in the shop until 1.3.17.
- **Every remaining shop row is purchasable** from the bottom-bar panels, including before its old wave gate: a wave lock no longer hides the buy button on permanent Ember / The Forge / Ancients rows. Ancients still need their Mithril unlock tap on the same row, then levels. In-run Cash upgrades keep their wave gates.
- **Cost text is gone** from Workshop, Ancients and The Forge buy buttons (no "next upgrade costs X", no "+37 • 1.2B"). The button shows only levels gained (e.g. `+37`); the cost is deducted automatically. The button is dimmed when you cannot afford one level or the stat is maxed. Research Bay rows still show Ember cost and time.
- **Chrono Leap and Rift Odds** (MAIN tab, gate wave 20, 100 ranks each; tier rework Dec 22, 2026). A rift only opens when both lines are at least rank 1. After a wave is actually played and cleared, one roll decides whether a rift opens and which tier it is. Rift Odds is the total chance a rift opens (23/3000, about 0.767%, per rank; 23/30, about 76.7%, at rank 100). At max Rift Odds and max Chrono Leap the outcomes per played wave are: common leap 1 in 2 (50%, skips 15–25 waves), rare leap 1 in 6 (about 16.7%, 45–65), lucky leap 1 in 10 (10%, 125–150), no leap about 23.3%. The split of an opened rift is 15 : 5 : 3 at every rank, and sizes inside a tier are equally likely. Sizes 1–14, 26–44 and 66–124 are never rolled. Chrono Leap is the *maximum* jump size: its maximum runs through the valid sizes only, from 15 at rank 1 to 150 at rank 100, never falling (58 valid sizes over 99 rank steps, so some neighbouring ranks share a maximum; see the table under [Research Bay](#research-bay)). A tier the maximum has not reached yet gives its share to common; a partly reached tier rolls evenly across its reached sizes. Rare leaps first become possible at Chrono Leap rank 20, lucky leaps at rank 56. Jumped waves grant ordinary (non-boss) wave Ember, cash, interest, recovery, the +1 Ember every 5 waves, the Mithril stone every 100 waves, and the ordinary non-boss mob-kill Ember and Cash of the mobs that wave would have spawned (with Tribute, Ember Gain and the stage Cash multiplier), and they count toward best wave. Boss waves in the jumped range are skipped (no boss fight, boss bounty, or boss diamonds). If the landing wave itself is a boss wave, the player arrives there and must fight that boss. A single leap never jumps over wave 20,000; after it, leaps work normally in the endless waves. A brief toast shows the waves actually jumped, labelled by the tier of the size rolled: **RIFT LEAP +N**, **RARE RIFT LEAP +N** or **LUCKY RIFT LEAP +N**. Run and lifetime stats track leaps triggered, waves leapt, and the largest leap. Research time is 1 hour at rank 1, rising geometrically to exactly 100 days at rank 100; Ember costs start at 750,000 and end at 6 billion. Bulk tiers apply. Save keys are additive (`CHRONO_LEAP`, `RIFT_ODDS`); existing saves keep their ranks; no version bump.

**1.3.11**
- **Bulk buy.** Every upgrade panel has a segmented **x1 / x10 / x25 / x50 / x100 / Max** toggle at the top (ASSAULT, SHIELD, VAULT, ANCIENTS, FORGE and the Research Bay). One tap on a row buys up to that many levels, stopping at the first level you cannot afford or at the line's cap. The cost label shows what the tap will do: `+37 • 1.2B` (levels bought • total price). The choice is remembered per panel (saved). Max buys as many as you can afford. Math: each level's own price is summed in a capped loop (never more than 100,000 steps, totals checked finite), so Max at high levels cannot freeze or overflow.
- **Research bulk.** A bulk research tap funds N consecutive levels of one line at once: the total Ember of all N levels is paid up front, and the line runs as ONE timer in ONE slot whose duration is the sum of each level's own time (after Mind of the Flame). When it finishes, all N levels land together. Capped at the line's max level; a line that is already running cannot be started again. Auto-research still queues one level at a time.
- **Home screen bottom bar (always visible).** Five tabs, left to right: **ASSAULT, SHIELD, VAULT, ANCIENTS, FORGE**, each with its own vector icon (ASSAULT: belt-fed light machine gun, SHIELD: golden heater shield, VAULT: line-art bank, ANCIENTS: radiant burst with crossed lightning, FORGE: glowing gold-purple upward chevrons with sparkles). Each opens its panel as a pop-up. Labels shrink and ellipsize so five tabs fit a 320 dp phone; every tab is at least 48 dp tall. The old Workshop button is replaced by the bar.
- **Research button.** A clearly visible **RESEARCH BAY** button sits right under Battle (not a bar tab) and opens the Research Bay pop-up.
- **In battle.** The same Research button and five-tab bar are at the bottom of the in-run pause overlay (gear), so every panel is reachable during a run; purchases apply to the live run when you resume. The old pause-menu rows stay.
- **The Forge tab.** Shows your The Forge level and multiplier (`×N.NN`), what it multiplies (Workshop / VAULT / defense stats, crits, ancient damage, all Ember income), the next milestone, and lets you buy levels with the bulk tiers, paid in Ember. Before 1.3.11 The Forge lived only on the in-run pause menu ("The Forge") and the debug override; it was not on the home screen. Those entry points are kept.
- **Auto Restart research (idle game).** New 10-level MAIN-tab line, **AUTO RESTART**, unlocked at best wave 15. Level 0 = locked. Once level 1 is researched, when the tower falls the run restarts on the **same stage** after a delay (table below). The results screen shows **"Auto restart in 0:25"** with **Cancel** and **Restart now**. A switch in **Settings** and on the Research row turns it on/off (default ON once unlocked; OFF never restarts). Works with Live stats: the countdown keeps running while the app is in the background, the new run keeps stepping headless, and every auto-restarted run is recorded in History / lifetime stats like any other. With Live stats OFF a backgrounded restart holds the new run paused until you return.
- Save: still v11. Additive keys `autoRestart` (default true) and `bulkTiers` (default x1) load from older saves with no migration needed.
- Settings pop-up and screen now include "Live stats", "Reset statistics" (from the 1.3.10 stats system) and the Auto restart switch.

**1.3.10**
- **Research Bay overhaul (save v11).** 67 lines and 2,673 levels (68 / 2,683 with Auto Restart in 1.3.11) across MAIN, ASSAULT, SHIELD and VAULT tabs, plus search. Five slots (slot 1 free; slots 2–5 cost 50 / 200 / 700 / 1,500 Diamonds). Diamond rush finishes a slot's remaining time; per-slot auto-research queues the next level when one finishes, including while the app is closed. Mind of the Flame and Research Discount are 99-level MAIN labs. Workshop lines use a deep cost/duration curve (10 minutes scaling to 7 days). Bay Expansion is retired; a v10 → v11 migration maps old Research Bay line levels, unlocks slots from the old Bay Expansion level, and refunds an in-flight Bay Expansion. Game Speed is unchanged as a 14-level project.
- **Boss Frequency** (5 levels on MAIN, unlocked at best wave 10): L0 stays every 10 waves; L1–L5 are every 9, 8, 7, 6 or 5 waves. More bosses mean more Ember, Diamonds and cash; bosses no longer drop Mithril.
- **Boss look and movement.** The Boss is drawn as a heavier eight-point star around a concentric octagon, in light gray (no fill, pulse, spin or hit flash; it faces the tower); its shape key stays `SPIRAL`. Every mob travels the straight line from its (perimeter) spawn to the tower (no zigzag or weave). Dash/pause is kept on Heptagon, Chevron and Clover, and only varies speed along that line.
- **Mithril scarcity.** Farmable Mithril is 1 each time a run clears a multiple of 100 waves (50 per 5,000 waves), independent of stage and Boss Frequency. Boss kills no longer grant Mithril (the one-time First Boss achievement is unchanged). Each stage has its own 24-wave Mithril milestone table, on the same waves as the Diamond/Ember milestones (60,212 across five stages), plus stage-clear and achievement awards. Existing saves are settled once on load; already-paid amounts are not clawed back.
- **Stats system.** A full-screen Stats panel (about 90% opaque dark backdrop) with tabs This Run / Lifetime / History and 11 collapsible sections (Records, Combat, Enemies, Survival, Economy, Build Insight, Trends, Stage Comparison, Habits, Enemy Codex, Store & Ancients). Round-4 subgroups sit inside those sections: Efficiency and Ember sources (Economy), Bosses (Enemies), Defense (Survival), Ancients (Store & Ancients), Research Bay / Sessions (Habits). Open it from the outlined chart icon next to pause, the pause menu, or the debug override / **Open Stats**. Close with X, back, or a swipe down. History keeps the last 10 runs, with a wave-by-wave damage (and health) chart. **Live stats** (Settings, default ON) keeps the run going behind the panel (refresh ~2/s) and on a background thread when the app is backgrounded; OFF pauses for a snapshot, as before. Settings also has **Reset statistics**. Counters are O(1), the save stays additive and bounded inside v11 (`lifetimeStats`, `liveStats`, `pendingLifetime`). A standalone **StatsActivity** shows lifetime and history outside a run.
- **Debug.** The management override can set Mithril, Ember and Diamonds (BALANCES rows; any non-negative value). Debug menus include Open Stats; the in-run override can open the Stats panel.

**1.3.9**
- Main menu stage selector: only the current stage is shown, with up and down arrows to step through stages 1–5 (no wrap; the end arrow is dimmed). Locked stages can be stepped to and are shown dimmed with their unlock condition; Battle is disabled until an unlocked stage is selected.

**1.3.8**
- Main menu: Battle starts the selected stage immediately (no pop-up or wave selection). Stage 1–5 chips sit above Battle; locked stages are dimmed and show their unlock condition. Best wave and multipliers are under the chips, with a Milestones link. The gear opens Settings as a pop-up; a Workshop button under Battle opens the ASSAULT / SHIELD / VAULT pop-up. Both close with X, back, or a tap outside.

## Dec 22, 2026 changes (Hell scaling, special mobs, Hollow Eye, Repulse, Impact, Pulse)

- **Hell scaling.** From wave 20,000 on, on every stage, mob health and damage double every 50 waves on top of the existing curves. Values stay finite and clamp at the largest finite number.
- **Special mobs unlock by wave.** The 11 special mobs no longer depend on The Forge level: the wave-500 group from wave 500, the wave-750 group from wave 750, the Double octagon from wave 900, so all 11 appear by wave 1,000.
- **Ability mob damage.** Every mob with a special ability has a damage multiplier above x1.0. The ranged Heptagon went from x0.9 to x1.2.
- **Elite tiers and Repulse.** Low-tier elites (the wave-500 group plus Hexagon, Heptagon, Octagon and Elongated hexagon) negate 5% of Repulse pushes, mid-tier (the wave-750 group) 15%, high-tier (Double octagon and Hollow Eye) 30%. The roll is once per Repulse push. Pulse and other pushes are unchanged.
- **Hollow Eye.** A high-tier elite from wave 1,000 on every stage, one at a time, in its own slot even when the field is full. It hovers at range, charges for about 5 s (its slit opens as it charges), then fires a beam that goes past the Wall, Barrier and Emberplate straight to Health. It dies to regular tower damage. Repulse pushes it, with the 30% high-tier negate. It is yellow-green, and the codex lists 21 shapes.
- **Rift Leap skipped-wave loot and the mob mix (merge fix).** The ordinary mob-kill Ember and Cash paid for skipped waves now follow the wave-based special mob unlocks (waves 500 / 750 / 900). Before the fix the merged code read The Forge level as the wave. Hollow Eye is left out of that payout: it is not part of the normal spawn pool and appears on its own timer.
- **Repulse erosion (mob side only).** The Workshop part of the Repulse chance keeps its full share through wave 10,000, falls linearly to 0.2 at wave 50,000 and stays flat after. Repulse Research (up to +10%) is added in full and never erodes. Without Research: 50/45/40/35% at waves 10,000/15,000/20,000/25,000 and 10% from 50,000. Maxed: 60/55/50/45% and 20%. It applies on all stages, to all mobs and the boss, and elite negation multiplies on top. The Repulse tile still shows its own number.
- **Impact removed.** Impact and Impact Research are gone, with no refund. Repulse keeps its own push distance. Old saves with Impact levels, or with Impact Research in progress, still load; the running Impact Research timer is dropped.
- **Pulse split.** Pulse became three tiles, each at half the old Pulse price:
  - **Pulse Rate**: max 80, every 12.0 - 0.1 x level s (4.0 s at L80), no Research.
  - **Pulse Damage**: 1 + 0.2 x level, x33 at L160 with Pulse Damage Research.
  - **Pulse Distance** (renamed from Pulse Reach): 25% of the way from the tower to the top edge at L0, +1% per level, 60% at L35, 100% at L75. Its Research is 20 levels. Shown as a percent; the ring is drawn at the real reach.
  - Unlocks: Pulse Rate and Pulse Damage at Stage 4 wave 1,000, Pulse Distance at Stage 4 wave 2,000.
  - Save v15: an old Pulse level goes to both Pulse Rate (up to 80) and Pulse Damage, and old Pulse Research becomes Pulse Damage Research, including a timer in progress. Saves older than v11 first convert legacy Pulse Research levels to deep levels. Pulse Distance levels above 75 and its Research above 20 are clamped.

## Features


**Core loop**
- One tower (a plain circle) anchored near the bottom centre on a plain black field; mobs spawn just above the top edge and charge it in straight lines, hitting it on contact. Portrait only, tuned for tall phones (Galaxy S25 Ultra, about 19.5:9). The status bar, display cutout and gesture-nav insets are all handled.
- Each wave spawns its mobs over **26.00 s** at 1x with no research, followed by a silent **7.00 s** breather (33.00 s per wave); [Wave Tempo](#wave-timing-wave-tempo) research (25 levels) shortens the spawn window to **13.00 s**. Up to **301** mobs can be alive at once (absolute limit 500).
- **Boss every 10 waves** (the default; [Boss Frequency](#research-bay) research shortens this to every 9, 8, 7, 6 or 5 waves). It is drawn as a heavier eight-point star around a concentric octagon in light gray (no fill, pulse, spin or hit flash), so it reads as the boss by size and outline weight. It's the biggest mob in the game: radius 0.11 of the screen width, against 0.0625 for the largest normal mob (a LARGE yin-yang). It's also the slowest, has 60x base HP (growing a further +1% per wave) and a shield, and hits hard at the wall. Its Ember reward is `50 × (wave ÷ 10)`, times the full Ember multiplier. That Ember is banked into the same balance that pays for Workshop upgrades and Research Bay projects. Killing it also drops Diamonds. It no longer drops Mithril — farmable Mithril is 1 each time a run clears a multiple of 100 waves (50 per 5,000 waves), independent of Boss Frequency. The Spiral is never part of the normal-mob pool.
- During a run you earn **Cash** and spend it on run-only upgrades (ATK / RATE / HP). Cash resets every run.
- Speed button: cycles **researched** speeds only, from 1x (always free) up to 15x, wrapping back to 1x. 2x through 15x are single-level [Research Bay](#research-bay) projects in a sequential chain. The simulation always uses fixed 1/60 s steps; higher speeds just run more steps per frame (the per-frame cap is 120, enough for a 0.1 s hitch at 15x). Each frame also has a 10 ms step budget: a very slow device plays in slow motion instead of falling behind and freezing the UI.
- **5 Stages** (25 planned, released over time), chosen with the up/down stage selector above Battle on the main menu. Each stage raises mob HP, damage and speed, pays a bigger Ember multiplier, keeps its own best wave, and has its own milestone reward table. See [Stages](#stages).

**Mobs: simple shapes, difficulty comes from behaviour**
- There are 20 mob shapes, each a straight-edged symmetrical polygon from `MobOutlines` (pure Kotlin geometry, cached as a unit-size `Path` per shape and scaled so the farthest vertex sits on the hitbox radius). By rank, simplest to most complex: chamfered bar, trapezoid, parallelogram; pentagon, hexagon, heptagon, octagon, elongated hexagon; four-point star, six-point star, chevron, dart, chamfered cross; nonagon, decagon, nested octagons, nested pentagons, nested hexagons; octagon framing a four-point star (elite); eight-point star around an octagon (boss). Circle, square, diamond and triangles are never used, and a unit test enforces this. The enum names (`ELLIPSE` ... `SPIRAL`) are the stable save / stats keys, so they did not change when the shapes did.
- Every mob is drawn the same way: a hollow outline in light gray `#C8CDD4` (1.9 dp, mitred corners, plus a faint halo) that faces the tower. Size tier (small / medium / large) is the only per-mob variation.
- Behaviour is set per shape:
  - movement: every mob travels the straight line from its spawn point to the tower (no zigzag, weave or other lateral motion). Dash/pause is kept on Heptagon, Chevron and Clover, and only varies speed along that line; ranged mobs stop on that line at the standoff range.
  - damage type: contact, ranged or piercing (piercing ignores half of your defense)
  - special traits: shields, splitting, ranged standoff shooting, regeneration
- Tier ranking:
  - common: ellipse, rounded rectangle, parallelogram
  - mid: pentagon, hexagon, trapezoid, ring, crescent
  - dangerous: heptagon, octagon, chevron, arrowhead, cross
  - boss-level: nonagon, decagon, star, clover, heart
  - endgame: yin-yang, a rare elite from wave 75
  - spiral: Boss only
- **Which tiers can spawn depends on the wave, the same on every stage** (`core/MobBehavior.kt → EnemyPool`). The Forge level no longer gates mobs. (Before this change the dangerous tier needed The Forge 1,001 and the boss-level and endgame tiers 5,001, but The Forge stops at 1,000, so 11 shapes could never spawn.)

  | Wave | Normal-mob pool |
  |---|---|
  | 1 – 499 | common + mid (unchanged) |
  | 500 – 749 | + dangerous |
  | 750 – 899 | + boss-level |
  | 900+ | everything, including the double octagon elite |

  The 500 / 750 / 900 steps (`EnemyPool.DANGEROUS_UNLOCK_WAVE`, `BOSS_LEVEL_UNLOCK_WAVE`, `ENDGAME_UNLOCK_WAVE`) are set so every special mob has appeared by wave 1,000, as requested. The Spiral is always the boss (every 10 waves by default, or sooner with Boss Frequency research) and never a normal mob.
- Within the allowed pool, the wave still shifts the mix toward harder tiers (mid from wave 3, dangerous from 12, boss-level from 30, endgame from 75).
- **Veteran traits keep late waves hard without the locked shapes.** Common and mid-tier mobs pick up behaviours as waves climb:
  - a shield from wave 40, growing to +100% HP by wave 440
  - regeneration from wave 200
  - piercing contact damage from wave 300
  - splitting on death from wave 500
  - up to +80% speed

  On top of that, HP and damage keep scaling: exponential up to wave 1,000, then polynomial (HP ×(w/1000)^4, damage ×(w/1000)^3), so even stage 24's wave 67,500 stays a finite number.

**Tower stats:** health, attack, defense (damage reduction %), attack speed, crit chance and crit factor, plus super crits from Diamond Perks.

**Main menu.** Title, a Settings gear (top right), an up/down **stage selector** (only the current stage is shown, with a **Reward multiplier ×N.N** line under the name — including when the stage is locked), a **Battle** button, a **Research Bay** button, and a five-tab bottom bar (ASSAULT, SHIELD, VAULT, ANCIENTS, FORGE) whose background spans the full screen width. Battle starts the selected unlocked stage immediately (no pop-up or wave sheet); if the selected stage is locked, Battle is disabled and the unlock condition is shown. The gear opens Settings as a pop-up (Restore purchases, Reset progress, Live stats, Reset statistics); each bar tab and Research Bay open a pop-up with the bulk-buy selector. All close with X, back, or a tap outside. A **Milestones** link under the selector shows that stage's Diamond, Ember and Mithril tables. The same Research button and five-tab bar are at the bottom of the **in-run pause overlay** (also edge-to-edge), which also lists Research Bay, Research (Mastery), Ancients, Diamond Perks, The Forge, Store and the full Workshop / Settings screens (or the debug override's "Open …" rows). The hidden debug gesture is unchanged: hold the gear for 2 s, then tap the EMBERWATCH title 5 times within 3 s.

**Progression menus (each is its own screen)**
1. **Workshop.** Three tabs, ASSAULT (20 upgrades), SHIELD (19) and VAULT (16). Ember buys permanent levels between runs; Cash buys temporary levels of the same upgrades during a run. See [Workshop](#workshop-assault--shield--vault).
2. **Ancients.** The fourth Workshop tab (next to ASSAULT / SHIELD / VAULT; also on the pause menu), opening at wave 20. Nine Ancients unlocked and upgraded with **Mithril**; they fire automatically on their cooldown during a run. See [Ancients and Mithril](#ancients-and-mithril). (The old Diamond Ancients were removed in 1.3.0 and the Diamonds spent on them were refunded into Diamonds.)
3. **Diamond Perks.** Paid with Diamonds, opening at wave 15: damage multiplier, health multiplier, crit-rate multiplier, critical factor, advanced crit rate, advanced crit factor, and super crits (a chance to crit again on a crit, with its own factor).
4. **The Forge.** One global multiplier that applies on top of every other window (Workshop, VAULT and defense stats included). It opens at wave 30, is capped at **level 1,000**, and is very expensive. Workshop, VAULT and Research Bay screens show the post-The Forge values. Buying a level mid-run updates live stats. See the formula and cost curve below.
5. **Research Bay.** (Separate from the endgame [Research tab](#research-tab-mastery).) Projects cost Ember plus real wall-clock time (no second currency). Timers keep going while the app is closed. Projects are gated by best wave. There are 5 slots: slot 1 is free, slots 2–5 cost Diamonds (see [Research Bay](#research-bay)).
   - **Instant Ember** is the flagship project: a single level costing 3,000,000 Ember and 20 hours, unlocked at best wave 10. Shots hit instantly as a hitscan beam, and Projectile Velocity research turns into pure fire rate (+3% per level).
   - The other projects are Starting Cash, Ember Rounds (damage), Health Research (health), Rapid Breech (fire rate), Projectile Velocity, Ember Ledger (Ember bonus), Ember Siphon (Ember yield), the Mind of the Flame / Research Discount meta labs, and a single **Game Speed** project with 14 levels (L1 = 2x … L14 = 15x; 1x is always free). See the table under [Research Bay](#research-bay).
6. **Ember multipliers.** Owned packs, Ember Ledger research, Ember Siphon, The Forge multiplier, the selected Stage's Ember multiplier and your permanent Stage milestone Ember bonuses all multiply together and apply to every Ember source: kills, wave bonuses and boss rewards. Starting Cash research raises your opening run cash. (The rewarded-ad 1.5x boost was removed in 1.3.5.)

**Store (Google Play Billing: five one-time non-consumables + three consumable Mithril packs)**

| Product id   | Suggested price | Effect |
|--------------|-----------------|--------|
| `no_ads`     | $4.99   | Ember Pack: 1.5x Ember forever (product id kept so existing buyers stay entitled) |
| `pack_epic`  | $19.99  | 2x Ember |
| `pack_tier3` | $39.99  | 3x Ember |
| `pack_tier4` | $149.99 | 4x Ember |
| `pack_tier5` | $499.99 | 10x Ember |

The top pack is shown as $499.99 here and as the fallback label in the app. If you'd rather charge a flat $500, set it to **$500.00** in Play Console. The app always shows Play's localized price, so no code change is needed.

Consumable Mithril Crates (see [Mithril](#mithril)). Each crate grants Mithril plus bonus Diamonds:

| Product id | Crate | Suggested price | Effect |
|---|---|---|---|
| `mithril_crate_1` | Crate 1 | $9.99  | +75 Mithril + 250 bonus Diamonds |
| `mithril_crate_2` | Crate 2 | $19.99 | +160 Mithril + 550 bonus Diamonds |
| `mithril_crate_3` | Crate 3 | $29.99 | +250 Mithril + 850 bonus Diamonds |
| `mithril_crate_4` | Crate 4 | $59.99 | +625 Mithril + 1,250 bonus Diamonds |
| `mithril_crate_5` | Crate 5 | $99.99 | +1,100 Mithril + 1,750 bonus Diamonds |

The retired packs `stones_small`, `stones_medium` and `stones_large` are no longer sold or shown, but an unconsumed purchase of one still grants its original Mithril and is then consumed.

All packs together give 1.5 × 2 × 3 × 4 × 10 = **360x**. Prices are set in Play Console, and the app shows `ProductDetails.formattedPrice`. A Restore Purchases button is included. Entitlements are stored separately from progress and are never wiped, not even by Settings → Reset progress.

### The Forge formula
```
base(L)      = 1 + 0.1·L               for L ≤ 10   (1.1, 1.2, … 2.0 at L10)
base(L)      = 2 · (L/10)^P            for L > 10   (continuous at L10)
milestone(L) = 1.05 ^ floor(L / 50)    (+5% compounding bonus every 50 levels)
multiplier   = base · milestone
P = ln(50 / 1.05^20) / ln(100) ≈ 0.6376  → multiplier(1000) = 100 exactly
```
Sample values: L10 = 2.00, L20 = 3.11, L50 = 5.86, L100 = 9.57, L500 = 39.5, L1000 = 100. The formula is defined past the cap (L6000 ≈ 41,000x) for future releases.

**Cost curve** (Ember to buy the next level, `Enhancement.cost`). Rebalanced Dec 26, 2026 for endgame gating; the multiplier curve is unchanged. Steep, strictly increasing, and finite:
```
L < 10        : 5,000,000,000 × 5.75^L
10 ≤ L < 70   : cost(9) × 1.285^(L − 9)
L ≥ 70        : cost(70) × 1.016^(L − 70)
```
| Level | Cost of next level | Cumulative Ember to reach this level |
|---|---|---|
| 0 (buy L1) | 5.00B | 0 |
| 10 | 44.1aa | 41.6aa (quadrillion) |
| 50 | 1.00ac | 3.52ac |
| 70 | 151ac | 530ac (sextillion) |
| 100 | 243ac | 6.29ad |
| 500 | 139ad | 8.69ae |
| 999 | 383ae | 23.9af |

The total cost from 0 to 1,000 is about 2.43e31. Past the cap the 1.016 growth continues and stays a finite Double.

**Number formatting** (`NumberFormat.compact`): K, M, B, T, then two-letter suffixes aa (1e15), ab (1e18), ac (1e21) … az, ba … zz (up to 1e2043). Every finite Double formats, for example "3.73ac". The multiplier applies to every magnitude stat (health, damage, regen, plating, thorns, cash and Ember amounts, interest cap, Starting Cash, and so on), to the bonus part of factors such as Ember Gain, Tribute and the crit / super-crit factors, and to percent and chance bonuses after which the existing caps still apply (Barrier 90%, Drain 5%, Last Stand 30%, Interest 10%, free-upgrade chances 25%, and the other chance caps). Ancient-weapon damage scales with attack. Count and geometry stats (orb / bounce / target counts, radii, range, periods, projectile speed, fire rate) stay unscaled. Damage-derived values (orbs, shockwave, mines, wall HP) inherit The Forge from health or damage and are not multiplied again.

---

## Project layout
```
app/src/main/java/com/toasteralley/emberwatch/
  core/      pure Kotlin (unit-tested): shapes, behaviours, wave rules, GameEngine,
             WorkshopDefinitions (all 3 tabs), StageDefinitions, StageMithril,
             Perks/Ancients/Enhancement/Research formulas, ResearchBay, BulkBuy, AutoRestart,
             Ember multipliers, Stats (This Run / Lifetime / History),
             save migrations, Products, SaveData, DebugGate + SecretGesture
  game/      GameView (SurfaceView loop + rendering + input), ShapeRenderer (Path cache)
  ui/        main menu (Battle, up/down stage selector, Research button, five-tab bottom bar, Settings and progression pop-ups),
             game screen (in-run pause menu, Stats panel), the progression screens,
             Store, Settings, StatsActivity
  billing/   BillingManager (PBL 8.3.0), EntitlementStore
  data/      SaveStore (single JSON save in SharedPreferences, with a version field)
app/src/debug/   management override (DebugTools, DebugMenuActivity, debug manifest)
app/src/release/ no-op DebugTools stub
public/          PWA icons, manifest.webmanifest, site.json, og-meta.html
tools/render_icons.py   regenerates the legacy mipmap PNGs and the PWA icons from the icon paths
```

---

## Build the APK in Android Studio

1. Install [Android Studio](https://developer.android.com/studio) (Ladybug or newer). It includes JDK 17, the Android SDK and the emulator.
2. Get the code: *File → New → Project from Version Control*, URL `https://github.com/CANYOK24/tower-defense.git`. Then switch to the `emberwatch` branch (*Git → Branches → origin/emberwatch → Checkout*). Or clone it in a terminal with `git clone -b emberwatch https://github.com/CANYOK24/tower-defense.git` and open the folder.
3. Let Gradle sync finish. If Android Studio offers to install SDK Platform 35 or build tools, accept.
4. **Debug APK:** *Build → Build App Bundle(s) / APK(s) → Build APK(s)*. When it's done, click *locate* in the popup. The file is `app/build/outputs/apk/debug/app-debug.apk`.
5. **Run it:** plug in an Android phone with USB debugging on (or create a virtual device in *Device Manager*), pick it in the device dropdown, and press **Run ▶**. You can also copy `app-debug.apk` to the phone and install it (allow "install unknown apps").
6. **Release build for Play:** *Build → Generate Signed App Bundle / APK → Android App Bundle*, then create or choose your upload keystore and pick `release`. The output `app-release.aab` is what you upload to Play Console (see below). The command-line steps below do the same thing.

## Building (command line)

Requirements: JDK 17 and the Android SDK (platform 35). Android Studio Ladybug or newer opens the project directly.

```bash
# set sdk.dir in local.properties, or export ANDROID_HOME
./gradlew clean assembleDebug assembleRelease testDebugUnitTest
```
Outputs:
- `app/build/outputs/apk/debug/app-debug.apk` (installable, includes the management override)
- `app/build/outputs/apk/release/app-release-unsigned.apk` (until you configure signing)

### Signed release (AAB for Play, APK for sideloading)
1. Create an upload keystore once and keep it safe. Never commit it:
   ```bash
   keytool -genkeypair -v -keystore ~/keys/emberwatch-upload.jks -alias upload \
     -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Create `keystore.properties` in the project root (it's git-ignored), or use `-P` flags or environment variables:
   ```properties
   RELEASE_STORE_FILE=/home/you/keys/emberwatch-upload.jks
   RELEASE_STORE_PASSWORD=...
   RELEASE_KEY_ALIAS=upload
   RELEASE_KEY_PASSWORD=...
   ```
3. Build:
   ```bash
   ./gradlew bundleRelease     # app/build/outputs/bundle/release/app-release.aab  (upload to Play)
   ./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
   ```
4. Raise `versionCode` / `versionName` in `app/build.gradle.kts` for every upload.

---

## Publishing on Google Play Console
1. **Create the app:** Play Console → *Create app*. Name it "Emberwatch", choose Game, set it to free, and accept the declarations. Use Play App Signing (the default), and the keystore above becomes your *upload* key.
2. **Upload a first build to Internal testing:** *Testing → Internal testing → Create release* → upload `app-release.aab`. In-app products can only be created after an APK/AAB that includes the Billing permission has been uploaded.
3. **Create the in-app products:** *Monetize → Products → In-app products*. Create five **one-time** products with exactly these ids: `no_ads`, `pack_epic`, `pack_tier3`, `pack_tier4`, `pack_tier5`. Set the prices ($4.99 / $19.99 / $39.99 / $149.99 / $499.99), titles and descriptions, then **Activate** each one. The app never consumes them, so they behave as permanent unlocks. Also create the five Mithril Crates `mithril_crate_1`, `mithril_crate_2`, `mithril_crate_3`, `mithril_crate_4`, `mithril_crate_5` ($9.99 / $19.99 / $29.99 / $59.99 / $99.99) and the five Diamond packs `gems_300`, `gems_750`, `gems_2100`, `gems_4000`, `gems_7500` ($5 / $15 / $30 / $50 / $100) as one-time products; the app **consumes** these after granting, so they can be bought again.
4. **Testers:** add testers to the internal track (an email list), and add the same accounts under *Settings → License testing* so they can buy with test cards without being charged. Install the app from the internal-testing opt-in link. Sideloaded builds signed with a different key can't buy.
5. **Store listing:** use the short and full descriptions (from `public/site.json`), the 512×512 icon (`public/icons/play-store-512.png`), a 1024×500 feature graphic and portrait phone screenshots.
6. **App content:**
   - *Ads:* declare **No ads**. This build contains no ad SDK and shows no ads.
   - *Data safety:* Purchase history goes through Google Play. Data is encrypted in transit. The game itself has no accounts and sends nothing to its own servers.
   - *Foreground service declaration (required, Android 14+ / targetSdk 34+):* the app declares one foreground service of type `specialUse` (`BackgroundPlayService`, subtype text in the manifest `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`). In *App content → Foreground service permissions* choose **Other (special use)**, describe it as: "Optional in-game feature unlocked through research (Ghost Garrison). While the player has left the app, it keeps the player's current game run simulating; an ongoing notification with a tap-to-return action is shown the whole time, the player can turn it off in Settings, and it stops by itself when the run ends or its time limit is used up." Add a short screen recording that shows unlocking the research, leaving the app, and the notification. Without this declaration Play review rejects the release. `POST_NOTIFICATIONS` needs no declaration; `WAKE_LOCK` is a normal permission.
   - *Content rating:* fill in the IARC questionnaire (simple shape violence, in-app purchases).
   - *Target audience:* 13+ is recommended. Choosing under-13 brings Families policy restrictions.
   - *Privacy policy URL:* required because of IAP.
7. Promote Internal → Closed → Production once testing passes. New personal developer accounts need a closed test with at least 12 testers for 14 days before production access.

---

## Management override (testing tool)

A hidden developer/admin menu for testing progression without grinding.

**It exists only in debug builds.** The menu code (`DebugTools`, `DebugMenuActivity`) lives in `app/src/debug/`, and its activity is declared in the debug-only manifest. Release builds compile a no-op stub from `app/src/release/`, and every entry point is also gated on `BuildConfig.DEBUG` through `core.DebugGate`. Saved debug flags (god mode, bypass gates, start wave) are ignored in release builds, and debug store grants are never loaded there. This matters because the menu can grant the paid Ember multipliers for free.

**Reset All** (DANGER, at the top of the menu) wipes shop / Ancient / The Forge / Research Bay progression back to starting levels after a confirm dialog, and keeps currencies, stages, history, perks, Mastery and paid research slots. It is not the same as Settings → Reset progress, which also clears Ember, waves and the rest of the save.

**How to open it (debug build):**
- **Main menu:** press and hold the gear icon (top right) for **at least 2 seconds** and release. Then, within 10 seconds, tap the **EMBERWATCH** title **5 times within 3 seconds**.
- **In a run:** hold the **II** (pause) button for 2 seconds and release. Then tap the **WAVE** label at top left 5 times within 3 seconds.

**Main-menu override:** bypass all progression gates (menus, research gates, stages); unlock all 5 stages (access only, no rewards); **set The Forge level to anything from 0 to 100,000, even above the cap** (mob tiers unlock by wave, not by The Forge); set the selected stage's best cleared wave (this pays its milestones); max all research (includes Game Speed at level 14), unlock all game speeds (sets Game Speed to level 14; toasts 'All game speeds unlocked'), or unlock only Instant Ember; max all Diamond Perks; complete running research timers now; set Ember, Diamonds, Mithril (BALANCES rows: whole row tappable, any non-negative value, toast confirmation) and best wave; start the next run at wave N; god mode; locally grant or revoke any store pack (not a real purchase). Research Bay debug rows: finish all research slots, unlock all research slots, grant 1,000 Diamonds.

**Ancients override (main menu):** set Mithril; unlock / lock each of the nine playable Ancients (free, no Mithril spent); unlock all nine; set any Ancient stat level; max all Ancient stats; unlock all nine Plus abilities; reset Ancients.

**Workshop override (main menu):** set any upgrade in any tab to any level (0..max), max one tab, max all three tabs, or reset the workshop.

**In-run override:** +1 wave, +10 waves, jump to wave N, force-spawn the Boss, toggle god mode, +1M cash, full heal, **trigger any Ancient now** (fires it immediately and restarts its cooldown; a locked Ancient is enabled for that run only), **Open Stats**.

---

## Workshop: ASSAULT / SHIELD / VAULT

The Workshop is split into three tabs, the same way on the Workshop screen and in the run.

- **Layout (1.3.43):** a two-column tile grid per tab (name and **Lv N** on the left; output stat over Ember cost on the right; gold **MAXED** tiles at a cap), a top-right buy-amount button (x1 / x10 / x25 / x50 / x100 / MAX), and a tap-for-details pop-up with the **BUY** button. Code: `ui/WorkshopGridUi.kt` (tiles, pop-up) and `core/WorkshopGrid.kt` (what a tile shows).

- **Between runs, Ember buys permanent levels.**
- **During a run, Cash buys temporary in-run levels of the same upgrades.** The in-run panel (bottom of the screen) has the same three tabs, can be collapsed or expanded (the choice is remembered), scrolls vertically through each tab (3 per row, drag with momentum, scrollbar on the right edge), and shows `Lv permanent+run`, the current effect and the Cash price. In-run levels reset when the run ends and stack on top of permanent levels; the effect is evaluated at the **total** level, and permanent + in-run can never exceed the upgrade's effective cap (its workshop max plus any Research Bay levels).
- Every upgrade's Ember cost curve, cash cost curve, max level, gate and effect formula live in one data file: `core/WorkshopDefinitions.kt`. Costs are `floor(base × growth^level)` — the Ember curve uses the permanent level, the cash curve uses the in-run level. All curves are monotonic and finite up to max level. Where `growth^L` would overflow a double before max level, the curve keeps the original exponential exactly up to a threshold and continues with a softer per-level growth (see the cost columns): Damage Ember exact to L5000 (~1e286, ~1e303 at L10,000), Damage cash exact to L2500; Health Ember exact to L5000, cash to L2500; Heal Ember exact to L4500, cash to L2500; Plating Ember exact to L4500, cash to L2500; Strike Rate softens after L300; Ember Gain softens after L200.
- In-run Cash upgrades are gated by your best wave reached (bypassed by the debug override). Permanent Ember buys on the Workshop panels are not wave-gated.
- The Forge still multiplies damage, health and Ember income on top. **Ember Gain** is a separate multiplicative factor in the Ember pipeline (`ember = base × packs × research × siphon × enhancement × stage × Ember Gain`), **Tribute** a separate factor in the cash pipeline (`cash = base × Tribute`). Menus show the Ember multiplier including your permanent Ember Gain.
- **Super Crit** combines multiplicatively with the Diamond Perk super crit: chance `1 − (1 − perk)(1 − workshop)`, factor `perkFactor × workshopFactor`.
- **D-Wave** works like the classic "skip a level" upgrade in reverse: each spawning enemy has the shown chance to be built with the stats (HP, damage, speed, veteran traits) of a wave **1..N waves lower**, N = `1 + l/10` (6 at max). Ember and cash rewards still use the current wave. Bosses are never degraded.
- **Damage order on the tower:** Barrier → Emberplate (formerly Plating; a flat block per hit, and a hit no bigger than the block does 0 damage) → Counterfire reflect (% of the raw hit) → Fortification absorbs → Last Stand (lethal hit: survive at 1% HP, "LAST STAND" popup) → Health.
- **Fortification:** with Fortification > 0, a steel bar sits just above the tower. Contact enemies stop at it and it absorbs all damage (contact and ranged) until it falls; it regenerates slowly and rebuilds after Phoenixwall seconds.
- **Recovery:** after each wave the tower heals `min(Rekindle, Rekindle Cap) × max HP`.
- **Interest:** after each wave you get `min(cash × Interest, Interest Cap × that wave's base cash)` (Interest Cap starts at 40 at L0).
- Rendering stays cheap: Satellites are small circles, Charges are small crosses, the Fortification is a bar and the Pulse is an expanding ring (only tower-side effects are round; no mob is a circle). Mobs are drawn as outline-only cutouts (no fills).

- **Strike Rate** (1.3.52) has two selectable curves that share `1 + 0.152 × l` up to L125 (20/s at L125). **Steady** (default) continues as `20 + 4 × ln(1 + (l − 125) / 50)` (L1000 ~31.67/s); **Blaze** continues as `20 × (l / 125)^1.2146` (L1000 = 250/s). Both have no max level. Research and Strike Rate Overdrive multiply on top with no tower ceiling. Up to 60/s the 1/60 s simulation fires individual projectiles (several per step when needed); above 60/s it fires in batches as hitscan with no per-shot objects (see 1.3.16).
- **Health** (max health) is shaped like The Tower's Health curve: `12 × (1 + l/10)^3 × exp(1.13 × max(0, (l − 7000)/1000)^2)`. Relative per-level gains shrink slowly through the middle and steepen again past L7000. Values: L0 12 · L1000 ~1.24e7 · L3000 ~3.27e8 · L5000 ~1.51e9 · L7000 ~4.13e9 · L8000 ~1.91e10 · L10000 ~3.1e14. Health Research, the Diamond Perk and The Forge still multiply it.
- **Heal** is a flat HP/s: `0.01 × HealthCurve(l)` (0 at L0), i.e. 1% of the Health value at the same level, multiplied by the same research / perk / The Forge multipliers as max health, with a **ceiling of 2.8% of current max health per second** (effective regen = `min(flat, 0.028 × maxHP)`; the UI shows `X/s (max 2.8%/s)`). Max level 10,000; old Health Regen levels (≤ 50) carry over 1:1.
- **Emberplate** (formerly Plating, flat block) is shaped like The Tower's Defense Absolute: `0.6 × l × (1 + l/40)^1.5 × exp(K × max(0, (l − 5000)/1000)^2)`, K ≈ 0.2415 (1.3.24). Values: L1 0.62 · L1000 ~7.9e4 · L3000 ~1.2e6 · L5000 ~4.2e6 · L6000 ~8.5e6 · L8000 ~1.2e8 · **L10000 = 1e10** (10 billion); the Research Bay line doubles it to 2e10, and Plating Mastery ×2 with The Forge ×150 bring a fully researched tower to ~6e12 (6 trillion). At least 10% of every hit still gets through.
- **Early balance:** Health starts at 12 instead of 100, so all enemy damage is scaled by 0.12 (`GameEngine.ENEMY_DAMAGE_SCALE`). Counterfire reflects in the old units and Drain heals in the new ones, so both keep their old strength. A fresh tower still reaches wave 11 in the simulation test.

### ASSAULT (14)

| Upgrade | Effect | Formula at total level `l` | Max | Ember cost (perm L) | Cash cost (run L) | Gate |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| **Strike** | Damage per shot | `10 + 1.5·(L − 1) + 9,999,985,011.5·((L − 1) / 9999)^4` for L ≥ 1, Lv 0 = 8.5 (L1 = 10, L10,000 = 10 billion); **no max level**, the same curve continues forever | none | Earlier price (25 × 1.14^L, ×1.008/level after L5000, power-law tail past L10,000, with the Dec 19 early-game discount) through L73; from L74 a compact piecewise model of the reference Damage price one sixth of 1% under it, with eased anchors L249 = 1,020,000 and L5,000 = 1,560,000,000; from L6,000 a slow power-law tail (Dec 21, 2026) | 15 × 1.16^L, ×1.03/level after L2500 | — |
| **Strike Rate** | Shots per second (20/s at L125; Steady ~31.7/s or Blaze 250/s at L1000, keeps growing) | `1 + 0.152 l` up to L125; then Steady (default) `20 + 4·ln(1 + (l − 125) / 50)` or Blaze `20·(l / 125)^1.2146`; **no max level** and no tower ceiling | none | 30 × 1.15^L, ×1.05/level after L300 | 20 × 1.18^L, ×1.06/level after L300 | — |
| **Strike Distance** | Targeting distance from the tower (0.25 of field height at L0, full height at L90) | `0.25 + 0.75 * (l / 90)` × worldH | 90 | 40 × 1.17^L | 25 × 1.20^L | — |
| **Ricochet (bounce chance)** (retired 1.3.17; hidden from the shop, save levels still apply) | Chance a hit bounces to nearby enemies (cap 50%, up to 3 bounces) | `(0.5 * l / 60.0).coerceAtMost(0.5)` · secondary `(1 + 2 * l / 60).coerceAtMost(3).toDouble()` | 60 | 180 × 1.20^L | 80 × 1.22^L | wave 12 |
| **Super Crit** (retired 1.3.17; hidden from the shop, save levels still apply) | Chance on a crit to multiply again (cap 40%); stacks with the Diamond Perk | `(0.4 * l / 95.0).coerceAtMost(0.4)` · secondary `1.5 + 0.05 * l` | 95 | 400 × 1.22^L | 150 × 1.24^L | wave 25 |
| **Firestrike** | Bonus damage per distance from the tower (L0 = 0, no change) | `0.80 * l / 100.0` (capped by distance 1) | 100 | 80 × 1.18^L | 40 × 1.20^L | wave 5 |
| **Chain Barrage** | Extra Chain Barrage targets (L0 = 1; existing saved levels still apply) | `1 + l` | 49 (50 targets) | 150 × 1.22^L through L30, then ×1.5 per level | 70 × 1.24^L | wave 8 |
| **Firestorm Chance** (1.3.61) | Chance per shot to start a Firestorm burst | `0.005 * l` (+0.5% per level; 30% at L60), plus `0.001` per Firestorm Chance Research level (200 levels, +20%) = 50% combined | 60 | 150 × 1.20^L | 70 × 1.22^L | wave 10 |
| **Firestorm** | Firestorm burst duration (L0 = 2 s, the old fixed duration) | `2.0 + 0.1 * l` | 35 | 150 × 1.20^L | 70 × 1.22^L | wave 10 |
| **Ricochet** | Ricochet jumps (L0 = 1; existing saved levels still apply; at most 10 since Dec 26, 2026) | `min(1 + l, 10)` | 8 | 180 × 1.20^L | 80 × 1.22^L | wave 12 |
| **Echo Reach** | Ricochet range (L0 = 0.35, the old hardcoded range) | `0.35 + 0.01 * l` | 50 | 180 × 1.20^L | 80 × 1.22^L | wave 12 |
| **Flashpoint** | Super-crit multiplier (L0 = 1, no extra; existing Super Crit levels still apply) | `1.0 + 0.0125 * l` (×2 at L80; not scaled by The Forge) | 80 | 400 × 1.22^L | 150 × 1.24^L | wave 25 |
| **Slagmelt** | Maximum Slagmelt shred (L0 = 0; existing saved levels still apply) | `2.0 * l / 60.0` | 60 | 250 × 1.21^L | 100 × 1.23^L | wave 20 |
| **Splash** | Chance a hit also damages nearby enemies (numerical only, no visuals; L0 = 0) | chance `0.5 * l / 60` · portion `0.25 * l / 60` | 60 | 200 × 1.21^L | 90 × 1.23^L | wave 15 |
| **True Damage** | Portion of damage that bypasses enemy shields (numerical only; L0 = 0). Workshop is 1%/level, capped at 50%. The Forge applies a special ×1–×2 factor (not the full global multiplier); the live value is clamped at 100%. True Damage Research is retired. | `0.01 × l` (capped at L50), times `1 + ln(forge) / ln(Enhancement.maxMultiplier())` clamped to [1, 2]; L50 × max The Forge = 100% | 50 | 250 × 1.21^L | 100 × 1.23^L | wave 18 |
| **Burn** | Damage over time on hit (numerical only, no visuals; L0 = 0) | DPS `0.2 * l / 60` of tower damage · duration `2 + 0.05 * l` s | 60 | 200 × 1.21^L | 90 × 1.23^L | wave 16 |

### SHIELD (19)

| Upgrade | Effect | Formula at total level `l` | Max | Ember cost (perm L) | Cash cost (run L) | Gate |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| **Health** | Tower max health | `120,000,000,000 × ((1 + 0.08101150350823116·L) / (1 + 0.08101150350823116·10,000))^3.017498264881374` (L0 = 200, L1 ≈ 253, L100 ≈ 157K, L1000 ≈ 119M, L5000 ≈ 14.9B, **L10,000 = 120 billion**); **no max level**, the same curve continues past L10,000 (L20,000 ≈ 970B) | none | 20 × 1.13^L, ×1.008/level after L5000 | 15 × 1.15^L, ×1.03/level after L2500 | — |
| **Heal** | Restores health per second: 1% of the Health value at the same level (ceiling 2.8% of max health/s) | `0.01 × healthCurve(l)` HP/s (0 at L0), effective `min(that, 0.028 × maxHP)` | 10,000 | 30 × 1.15^L, ×1.008/level after L4500 | 20 × 1.18^L, ×1.03/level after L2500 | — |
| **Barrier** | Damage reduction (cap 75%) | `0.75 * (1 - 0.985.pow(l))` | 300 | 40 × 1.16^L | 30 × 1.19^L | — |
| **Emberplate** (formerly Plating) | Flat damage blocked from every hit (after Barrier); a hit no bigger than the block does 0 damage | The Tower's Defense Absolute value curve, 0.006% higher, through L5,000 (L5,000 = 80,219,201); past L5,000 a slow power ramp with the same slope (about L^3.44), forever; **no level cap** (Dec 22, 2026) | none | The earlier price (35 × 1.15^L with the Dec 19 early discount) through L40; from L41 The Tower's Defense Absolute coin curve scaled so L5,000 = **78,597,346** Ember; slow power ramp L5,000 to L20,000, then a steeper climb of ×1.001 per level after L20,000; finite at every level | The Tower's Defense Absolute cash curve, 0.006% cheaper; L3-L114 keep the earlier cheaper price; slow power ramp L5,000 to L20,000, then ×1.001 per level after L20,000 | wave 3 |
| **Counterfire** | Reflects % of damage taken back at the attacker (cap 100%) | `(0.02 * l).coerceAtMost(1.0)` | 50 | 80 × 1.18^L | 40 × 1.20^L | wave 6 |
| **Drain** | % of damage dealt heals the tower (cap 5%) | `(0.001 * l).coerceAtMost(0.05)` | 50 | 150 × 1.20^L | 70 × 1.22^L | wave 10 |
| **Repulse** | Chance a hit pushes the enemy back up (cap 50%; bosses resist 80%) | `(0.01 * l).coerceAtMost(0.5)` · secondary `(0.02 + 0.0012 * l).coerceAtMost(0.08)` | 50 | 60 × 1.18^L | 35 × 1.20^L | wave 4 |
| **Satellites** | Orbiting projectiles that damage enemies they touch (up to 4) | `orbCount(l).toDouble()` · secondary `0.5 + 0.05 * l` | 60 | 300 × 1.22^L | 120 × 1.24^L | wave 15 |
| **Pulse Rate** | How often the pulse fires (L0 off; L1 every 11.9 s, down to every 4.0 s at L80; no Research line) | `if (l == 0) 0.0 else (12.0 - 0.1 * l).coerceAtLeast(4.0)` | 80 | 150 × 1.21^L | 60 × 1.23^L | wave 18 |
| **Pulse Damage** | Pulse damage as a multiple of tower damage (x33 at L160 with Pulse Damage Research) | `1.0 + 0.2 * l` | 80 | 150 × 1.21^L | 60 × 1.23^L | wave 18 |
| **Last Stand** | Chance to survive a lethal hit at 1% health (cap 30%) | `(0.005 * l).coerceAtMost(0.3)` | 60 | 500 × 1.24^L | 200 × 1.26^L | wave 25 |
| **Fortification** | A fortification above the tower that blocks contact and absorbs damage first (up to 200% of max health) | `(0.05 * l).coerceAtMost(2.0)` | 40 | 150 × 1.19^L | 60 × 1.21^L | wave 12 |
| **Phoenixwall** | Fortification regenerates, and rebuilds faster after it falls (min 8 s) | `(30.0 - 0.4 * l).coerceAtLeast(8.0)` · secondary `(0.001 * l).coerceAtMost(0.05)` | 55 | 150 × 1.19^L | 60 × 1.21^L | wave 12 |
| **Charges** | Periodically lays charges in the lane that explode on contact | `if (l == 0) 0.0 else (10.0 - 0.1 * l).coerceAtLeast(2.0)` · secondary `2.0 + 0.3 * l` | 80 | 250 × 1.21^L | 100 × 1.23^L | wave 20 |
| **Wisp Whirl** | Satellite orbit speed (L0 = 2.5, the old hardcoded rate) | `2.5 + 0.1 * l` | 40 | 300 × 1.22^L | 120 × 1.24^L | wave 15 |
| **Pulse Distance** | How far the pulse reaches, as a share of the way from the tower to the top edge (25% at L0, 60% at L35, 100% at L75; shown as a percent) | `(0.25 + 0.01 * l).coerceAtMost(1.0)` | 35 | 150 × 1.21^L | 60 × 1.23^L | wave 18 |
| **Charge Drop** | Chance a slain enemy leaves a Charge (L0 = 0) | `0.3 * l / 50.0` | 50 | 250 × 1.21^L | 100 × 1.23^L | wave 20 |
| **Charge Yield** | Charge explosion damage × tower damage (L0 = old Charges secondary) | `2.0 + 0.3 * l` | 80 | 250 × 1.21^L | 100 × 1.23^L | wave 20 |
| **Charge Blast** | Charge explosion radius (L0 = 0.12, the old hardcoded splash) | `0.12 + 0.004 * l` | 50 | 250 × 1.21^L | 100 × 1.23^L | wave 20 |

### VAULT (16)

| Upgrade | Effect | Formula at total level `l` | Max | Ember cost (perm L) | Cash cost (run L) | Gate |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| **Ember Gain** | Multiplies ALL Ember income: kills, wave rewards, bosses (×100 at L1000) | `max(1 + 0.03 l, 100^(l/1000))` | 1000 | 100 × 1.16^L, ×1.05/level after L200 | 50 × 1.20^L, ×1.06/level after L200 | — |
| **Tribute** | Multiplies ALL cash income: kills and wave rewards | `1.0 + 0.03 * l` | 100 | 60 × 1.15^L | 30 × 1.18^L | — |
| **Interest Per Wave** | Cash interest on held cash after each wave (cap 10%, max 40x wave cash) | `(0.002 * l).coerceAtMost(0.10)` | 50 | 200 × 1.20^L | 80 × 1.22^L | wave 5 |
| **Free Assault** | Chance an in-run ASSAULT purchase is free (cap 25%) | `(0.005 * l).coerceAtMost(0.25)` | 50 | 250 × 1.21^L | 100 × 1.23^L | wave 8 |
| **Free Shield** | Chance an in-run SHIELD purchase is free (cap 25%) | `(0.005 * l).coerceAtMost(0.25)` | 50 | 250 × 1.21^L | 100 × 1.23^L | wave 8 |
| **Free Vault** | Chance an in-run VAULT purchase is free (cap 25%) | `(0.005 * l).coerceAtMost(0.25)` | 50 | 250 × 1.21^L | 100 × 1.23^L | wave 8 |
| **D-Wave** | Chance a spawning enemy uses the stats of an earlier wave (cap 50%, 1..6 waves lower) | `(0.01 * l).coerceAtMost(0.5)` · secondary `(1 + l / 10).toDouble()` | 50 | 1000 × 1.30^L | 400 × 1.32^L | wave 15 |
| **Rekindle** | Heals % of max health at the end of each wave (cap 50%) | `(0.01 * l).coerceAtMost(0.5)` | 50 | 80 × 1.17^L | 40 × 1.20^L | wave 3 |
| **Rekindle Cap** | Cap on the per-wave heal, % of max health (10% -> 100%) | `(0.10 + 0.01 * l).coerceAtMost(1.0)` | 90 | 80 × 1.17^L | 40 × 1.20^L | wave 3 |
| **Tribute Per Wave** | Flat cash paid at the end of each wave (L0 = 0) | `2.0 * l` | 150 | 60 × 1.15^L | 30 × 1.18^L | — |
| **Wave Ember** | Flat Ember paid at the end of each wave (L0 = 0) | `1.0 * l` | 150 | 100 × 1.16^L | 50 × 1.20^L | — |
| **Extra Heal Chance** | Chance of an *extra* recovery heal each wave (L0 = 0; the base end-of-wave heal still always applies) | `0.3 * l / 60.0` | 60 | 80 × 1.17^L | 40 × 1.20^L | wave 3 |
| **Interest Cap** | Interest is capped at this many times the wave's base cash (L0 = 40, the old constant) | `40.0 + 0.5 * l` | 90 | 200 × 1.20^L | 80 × 1.22^L | wave 5 |
| **Boss Heal Chance** | Chance a boss kill grants an extra recovery heal (L0 = 0) | `0.5 * l / 40.0` | 40 | 80 × 1.17^L | 40 × 1.20^L | wave 10 |
| **Smokescreen** | Chance a spawning enemy keeps a lower wave's damage (L0 = 0) | `0.35 * l / 80.0` | 80 | 1000 × 1.30^L | 400 × 1.32^L | wave 15 |
| **Firebreak** | Chance a spawning enemy keeps a lower wave's health (L0 = 0) | `0.35 * l / 80.0` | 80 | 1000 × 1.30^L | 400 × 1.32^L | wave 15 |


**Research Bay lines.** Every Workshop upgrade (all three tabs) except Health (which has no level cap; its Research Bay line was removed, and older saves that hold its levels or a running timer load without it) has a matching Research Bay project named *<Upgrade> Research*, with 10 levels. Since the v11 overhaul each line is a deep research line of 25–100 levels (100 for caps ≥ 1,000, 75 for ≥ 200, 50 for ≥ 100, 40 for ≥ 80, 30 for ≥ 50, else 25); each level adds +10 (cap ≥ 10,000), +5 (cap ≥ 1,000) or +2 extra workshop levels. The total extra levels per upgrade equal the old 10-level Research Bay lines. Values at the original workshop cap are unchanged; buying the extra levels continues the formula past that cap (Damage, Health and Plating: ×2 over the L10,000 value across the full 1,000 extra levels). Lines are listed in the Research Bay under the Assault / Shield / Vault groups.

**The Tower comparison (for mapping only).** The Tower's workshop tabs are Attack, Defense and Utility (48 upgrades). Emberwatch's third tab is **VAULT**, not Utility. New Emberwatch upgrades use our own names; The Tower's Utility / Defense labels are a comparison note only and do not appear in the app.

Levels of uncapped upgrades (Strike, Strike Rate, Health, Emberplate) are not clamped down to a max level on load.
Saves from 1.1.0 (save v2) are migrated to save v3: Attack → Damage, Attack Speed, Crit Chance, Crit Factor keep their names, Health → Health, Defense → Barrier.
Save v4 renames the Shield keys (HEALTH → HEALTH, HEALTH_REGEN → HEAL, DEFENSE_PCT → BARRIER, DEFENSE_ABS → PLATING, THORNS → COUNTERFIRE, LIFESTEAL → DRAIN, KNOCKBACK → REPULSE, ORBS → SATELLITES, SHOCKWAVE → PULSE, DEATH_DEFY → LAST_STAND, WALL_HEALTH → FORTIFICATION, WALL_REBUILD → RECONSTRUCTION, LAND_MINES → CHARGES). On every load, workshop levels are clamped to the current max levels (e.g. Crit Factor 500 → 175) and unknown keys are dropped.

## Research Bay

Timers run on the real wall clock (they keep going while the app is closed). Costs are Ember + real time only. Existing projects (Instant Ember, Starting Cash, Ember Rounds, Health Research, Rapid Breech, Projectile Velocity, Ember Ledger, Ember Siphon) pay only their former Bounty cost, now billed as Ember.

**Auto Restart (1.3.11).** Core group, gate wave 15, 10 levels. Level 0 is locked. The delay is the wait between the tower falling and the next run starting on the same stage:

| Level | Restart delay | Research time (this level) | Ember cost (this level) |
|------:|---------------|----------------------------|-------------------------|
| 1 | 60 min | 2 h | 1,000,000 |
| 2 | 35 min | 3 h 24 min | 2,000,000 |
| 3 | 20 min | 5 h 48 min | 4,000,000 |
| 4 | 12 min | 9 h 52 min | 8,000,000 |
| 5 | 6 min | 16 h 48 min | 16,000,000 |
| 6 | 4 min | 1 d 4 h 35 min | 32,000,000 |
| 7 | 2 min | 2 d 0 h 39 min | 64,000,000 |
| 8 | 75 s | 3 d 10 h 50 min | 128,000,000 |
| 9 | 45 s | 5 d 20 h 59 min | 256,000,000 |
| 10 | 25 s | **10 d exactly** | 512,000,000 |

Research time is geometric from 2 h to 10 days (ratio 120 over nine steps, rounded to the minute, last level exactly 10 days; Mind of the Flame shortens it). Ember cost doubles each level (before Research Discount), between Boss Frequency's first level and Game Speed's last. Source: `core/AutoRestart.kt`.

### Multi-Buy (formerly Bellows Draw, 1.3.56)
Core group, gate wave 0, 4 levels. Level 0 (every new and old save) leaves only x1 usable in a run. Each level unlocks the next in-run buy-amount tier. Only the in-run bar is gated; the Workshop buy amount is unchanged. Source: `core/BellowsDraw.kt`.

| Level | Unlocks in runs | Research time (this level) | Ember cost (this level) |
|------:|-----------------|----------------------------|-------------------------|
| 1 | x10 | 30 min | 5,000 |
| 2 | x25 | 4 h | 50,000 |
| 3 | x50 | 1 day | 250,000 |
| 4 | x100 and Max | 3 days | 1,000,000 |

### Overdrive research (1.3.16)
Nine lines, open from a fresh save (gate wave 0), 1,000 levels each: **ASSAULT** Strike, Strike Rate, Strike Distance; **SHIELD** Health, Heal, Barrier; **VAULT** Ember Gain, Tribute, Interest Per Wave (`ResearchProject.OD_*`, source `core/Research.kt → Overdrive`).

- **Effect:** `100^(L/1000)`, applied to the stat only after the level's timer completes. L1 ×1.0046, L100 ×1.585, L250 ×3.162, L500 ×10, L750 ×31.62, L1000 ×100 (exactly). It multiplies the stat's Workshop value, so it stacks with permanent and in-run levels.
- **Caps that still hold:** Barrier 90%, Interest 10%, Heal 2.8% of max health/s, Strike Distance 4.0 (past the field diagonal). Barrier and Interest start at 0, so they need a Workshop level first.
- **Time** (same for all nine, before Mind of the Flame): levels 1-100 take **24 h in total**, 864 s (14 min 24 s) each = 86,400 s; levels 101-1000 take **100 days in total**, 9,600 s (2 h 40 min) each = 8,640,000 s. Bulk and hold sum the per-level times.
- **Ember cost** (before Research Discount): `floor(500 × (1e14)^(L/999))` for level L to L+1: 500 at L0, 12.2K at L99, 1.59M at L250, 5.08B at L500, 16.2T at L750, 5e16 at L999.
- Hold-to-repeat still adds levels to the running batch (one slot, one summed timer), one level per tick. The Bay no longer has buy-amount chips.

### Ghost Garrison (background play)
Core group, gate wave 12, 5 levels. Source: `core/BackgroundPlay.kt` (research and gating), `core/BackgroundRunHost.kt` (the host that steps the engine and settles runs), `service/BackgroundPlayService.kt` (foreground service and notification).

| Level | Max time away | Research time | Ember |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 30 min | 1 h | 1,000,000 |
| 2 | 2 h | 2 h 55 min | 3,000,000 |
| 3 | 6 h | 8 h 29 min | 9,000,000 |
| 4 | 12 h | 1 d 0 h 43 min | 27,000,000 |
| 5 | no limit | **3 d exactly** | 81,000,000 |

Research time is geometric from 1 h to 3 days (rounded to the minute); Ember triples each level (before Research Discount). The Bay queues one level per tap; hold-to-repeat still adds one level at a time.

**How it works.** When the game screen stops while a run is live (and Ghost Garrison is unlocked and ON), it hands the engine to a `BackgroundRunHost` and starts `BackgroundPlayService`. The host owns the engine until the player returns, so the run survives even if Android destroys the Activity (the notification, or the Battle button on the same stage, picks it up again; Battle on a *different* stage ends the parked run as abandoned). Every 5 s the host banks Ember and writes the crash-recovery snapshot. A run you paused by hand stays paused. If the tower falls, the host settles the run exactly once; with Auto Restart active it runs the countdown and starts the next run on the same stage, otherwise the notification reads "Your run is over".

**Battery and system impact.** The simulation runs on one low-rate background thread (it wakes about 40 times a second to advance the game in real time; nothing is drawn). While it runs the service holds a *partial* wake lock (CPU only, screen can sleep) that is renewed every 2 s with a 10-minute timeout, so a dead service can never hold it, and it is released when the run pauses, ends or you return. Expect roughly the drain of a light background app; level limits cap it, and Settings → Background play → OFF disables it. Android 12+ only lets an app start a foreground service from the foreground, so the service is started as the screen stops; if Android refuses, the run still continues in the same process (as Live stats does) but may be frozen by the system, and nothing crashes.

**Live stats.** Settings → Live stats (default ON) already kept a run stepping in-process while backgrounded, with no service. Ghost Garrison takes over when it is active; with it locked or OFF, Live stats behaves as before.

**Chrono Leap and Rift Odds (1.3.12; tier rework Dec 22, 2026).** Core group, gate wave 20, 100 ranks each. Both must be at least rank 1 or no rift opens. After a wave is actually played and cleared, one roll decides the outcome (jumped waves do not roll again). Rift Odds sets the total chance a rift opens (23/3000, about 0.767%, per rank; 23/30, about 76.7%, at rank 100). Odds and skip sizes updated Dec 22, 2026 (previously 0.25% per rank to 25%; common 5–15, rare 35–45, lucky 50–150). Chrono Leap supplies the *maximum* jump size, and the roll picks a tier and then a size inside it.

| Rank | Chrono Leap max waves | Rift Odds | Research time (this rank) | Ember cost (this rank) |
|-----:|----------------------:|----------:|---------------------------|------------------------|
| 1 | 15 | 0.767% | 1 h | 750,000 |
| 25 | 48 | 19.17% | 6 h 36 min | 6,626,205 |
| 50 | 62 | 38.33% | 1 d 23 h 6 min | 64,105,262 |
| 75 | 136 | 57.5% | 14 d 13 min | 620,186,725 |
| 100 | 150 | 76.67% | **100 d exactly** | 6,000,000,000 |

Research time is geometric from 1 hour to 100 days (ratio 2,400 over 99 steps, last rank exactly 100 days; Mind of the Flame shortens it). Ember cost is geometric from 750,000 to 6 billion (ratio 8,000 over 99 steps, last rank exact). The Bay queues one level per tap; hold-to-repeat still adds one level at a time.

Leap tiers at max Rift Odds and max Chrono Leap (the split of an opened rift is 15 : 5 : 3 at every Rift Odds rank, scaled by that rank's total chance). Sizes inside a tier are equally likely:

| Tier | Leap sizes | Chance per played wave | Sizes in tier | Chance per size | Toast |
|------|-----------:|-----------------------:|--------------:|----------------:|-------|
| Common | 15–25 | 1 in 2 (50%) | 11 | 4.545% | RIFT LEAP +N |
| Rare | 45–65 | 1 in 6 (16.67%) | 21 | 0.794% | RARE RIFT LEAP +N |
| Lucky | 125–150 | 1 in 10 (10%) | 26 | 0.385% | LUCKY RIFT LEAP +N |
| No leap | — | 23.33% | — | — | — |

Below max Chrono Leap a tier the maximum has not reached yet gives its share to common, and a partly reached tier rolls evenly across the sizes up to the maximum. Rare leaps first become possible at Chrono Leap rank 20 (maximum 45), lucky leaps at rank 56 (maximum 125). A seeded statistical test in `RiftLeapTest` checks the about 23.33 / 50 / 16.67 / 10 split, that no size outside the tiers is ever rolled, and that rolls never pass the maximum. The run RNG (seeded per run) draws the outcome, so a given seed is reproducible.

Average waves gained per wave actually played at max ranks: before the rework 0.80 × 5.55 ≈ **4.44**; after it 0.20 × 10 + 0.04 × 40 + 0.01 × 100 = **4.6**; after the Dec 22, 2026 odds and size update 1/2 × 20 + 1/6 × 55 + 1/10 × 137.5 ≈ **32.92**. Skipped waves now also pay the ordinary non-boss mob-kill Ember and Cash of the mobs they would have spawned, which they did not before, so Ember and Cash per real minute rise by much more than the wave-count change: roughly ×2.8 at wave 10 and about ×5.2–5.4 from wave 500 on (assuming every mob of a played wave is killed), against about ×1.03 from the extra waves alone.

Boss waves between the cleared wave and the landing wave are skipped: no boss spawns, no boss kill, no boss bounty or boss diamonds. Those skipped boss waves still grant ordinary (non-boss) wave Ember, the ordinary non-boss mob-kill Ember and Cash, and the other non-boss clear rewards listed above, but not the boss bounty or boss diamonds. If the landing wave itself is a boss wave, the player lands on it and must fight that boss. A leap never jumps over the stage's final milestone `fullRewardWave` (wave 20,000 on every stage), so that wave is always played; once it is cleared there is no cap and leaps work normally in the endless waves after it. A **RIFT LEAP +N**, **RARE RIFT LEAP +N** or **LUCKY RIFT LEAP +N** toast shows the waves actually jumped, labelled by the tier of the size rolled. Stats (run and lifetime) record leaps triggered, waves leapt, and the largest leap. Source: `core/RiftLeap.kt`.

**Buying research (1.3.21).** The Bay no longer has buy-amount chips. Each tap (or hold-to-repeat tick) queues one level of a line. Hold still adds levels to the running batch as a single timer. Workshop, Ancients, and The Forge keep the x1 / x10 / x25 / x50 / x100 / Max selector.

**Overhaul (save v11).**
- **Groups (1.3.21):** one vertically scrollable page of icon tiles, all groups open at once, plus SEARCH. **Core** holds Game Speed, Mind of the Flame, Research Discount, Boss Frequency, Auto Restart, Chrono Leap, Rift Odds, Ghost Garrison, and Watchfire Convergence. Assault, Shield, and Vault hold their Workshop Research Bay lines and Overdrives, plus the former MAIN combat / cash lines (Ember Rounds, Rapid Breech, Instant Ember, Projectile Velocity on Assault; Health Research on Shield; Starting Cash, Ember Ledger, Ember Siphon on Vault). **The Forge** holds research for every Enhancement-tab upgrade (The Forge Research). The old MAIN / ASSAULT / SHIELD / VAULT toggle tabs are gone.
- **80 lines, 11,763 levels** (Dec 22, 2026 count, after Impact Research was retired, Pulse Research became Pulse Damage Research and Wave Tempo went from 150 to 25 levels; the overhaul started with 72 lines and 2,889 levels): 55 Workshop lines = 2,260 levels (Assault 825, Shield 840, Vault 595); Core = 629 (classic 197 including Watchfire Convergence, Game Speed 14, Boss Frequency 5, Auto Restart 10, Ghost Garrison 5, Chrono Leap 100, Rift Odds 100, meta labs 99 + 99).
- **Workshop line cost:** `floor(1000 × 1e9^(L / maxLevel))` Ember (finite, escalating). Duration: 10 min growing geometrically to 7 days on the last level.
- **Slots:** 5. Slot 1 is free. Slots 2/3/4/5 cost **50 / 200 / 700 / 1,500 Diamonds** (2,450 total). One project per slot, one level of a line at a time. Bay Expansion is retired.
- **Rush:** finishes the slot's entire remaining time for `ceil(4 × hours^0.95)` Diamonds, min 1, cap 750. That is 4 for 1 h, 82 for 1 day, 521 for 7 days.
- **Auto:** a per-slot toggle that queues the next level of the same line when one finishes, if affordable. It also chains through offline time.
- **Mind of the Flame:** 99 levels, +0.02x each (x2.98 at max). It does not speed up its own levels. Cost `20,000 × 1.17^L`.
- **Research Discount:** 99 levels, −0.3% Ember each (−29.7% at max). It does not discount its own levels. Cost `25,000 × 1.17^L`.
- **Clock safety:** timers are wall-clock. Remaining time is clamped to [0, duration], a clock set backwards re-bases the timer, and additions saturate (no negative or overflowing times).
- **Boss Frequency:** 5 levels in the Core group (unlocked at best wave 10). L0 (unresearched, every existing save) stays every 10 waves. L1–L5 make the boss appear every 9, 8, 7, 6 and 5 waves. Base times are 1, 2, 3, 4 and 5 days (Mind of the Flame applies). Base Ember costs are 500,000 / 1,500,000 / 4,000,000 / 10,000,000 / 25,000,000 (Research Discount applies). `bossReward` and the Diamond / Ember / cash boss loot formulas are unchanged, so more bosses means more Ember, Diamonds and cash. Mithril is no longer a boss drop.
- **v10 → v11 migration:** old Research Bay line level L maps to `ceil(L × oldPerLevel / newPerLevel)` (never fewer workshop levels). Bay Expansion level b gives 2 + b unlocked slots, and an in-flight Bay Expansion is refunded. Game Speed levels and timers are untouched.

**Game Speed** is one Research Bay project with 14 levels. 1x is always free (level 0). Level k unlocks the next speed in order: L1 = 2x, L2 = 3x, …, L14 = 15x. Only one level can be researched at a time (normal Research Bay behaviour). The row shows the current cap and the next level, e.g. `Game Speed — up to 5x; next: 6x, 8 days, 6,000,000 Ember`. Costs escalate along the chain (the 5x level is 3,000,000 Ember, matching Instant Ember). Durations for 2x, 3x, 5x, 7x, 10x, 13x and 15x are exact; the in-between entries (4x, 6x, 8x, 9x) were raised just enough that duration never decreases as speed increases (the raw values 4x=2d, 6x=5d, 8x=8d, 9x=10d would have dipped below the previous speed).

| Level | Unlocks | Duration | Ember |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 0 | 1x (always free) | — | — |
| 1 | 2x | 1 day | 250,000 |
| 2 | 3x | 3 days | 750,000 |
| 3 | 4x | 5 days | 1,500,000 |
| 4 | 5x | 7 days | 3,000,000 |
| 5 | 6x | 8 days | 6,000,000 |
| 6 | 7x | 9 days | 12,000,000 |
| 7 | 8x | 10.5 days | 25,000,000 |
| 8 | 9x | 11 days | 50,000,000 |
| 9 | 10x | 12 days | 100,000,000 |
| 10 | 11x | 14 days | 200,000,000 |
| 11 | 12x | 16 days | 400,000,000 |
| 12 | 13x | 20 days | 800,000,000 |
| 13 | 14x | 30 days | 1,500,000,000 |
| 14 | 15x | 50 days | 3,000,000,000 |

**Save migration (v6 → v7).** Existing players previously had 2x, 3x and 5x for free. Those speeds are **not** granted — they must be researched, starting at 2x. If a saved speed index points at a speed that isn't unlocked, it is reset to 1x.

**Save migration (v9 → v10).** The three stored currencies are renamed and merged. **Ember** is the former Bounty pool plus any former Cores (1:1). **Diamonds** keep their name (later builds briefly stored them under the legacy `gems` key, which still loads). **Mithril** is the former Stones. Old JSON keys (`bounty`, `cores`, `diamonds`, `stones`) still load; new writes use `ember`, `diamonds` and `mithril` only. Research Bay projects now cost Ember + real time only. Play product ids (`no_ads`, `pack_*`, `stones_small` / `stones_medium` / `stones_large`) are unchanged. The `no_ads` title is Ember Pack (1.5x Ember).

**Save migration (v7 → v8).** The 14 one-level projects `GAME_SPEED_2X` … `GAME_SPEED_15X` become the single `GAME_SPEED` project. The new level is the highest *contiguous* unlocked chain from 2x (so 2x+3x+4x becomes level 3; a gap, e.g. 2x+3x+5x, stops at 3x = level 2). An in-progress per-speed timer for the *next* tier is converted to a `GAME_SPEED` timer at that level, with its remaining time kept. An in-progress timer that is not the next contiguous tier is refunded (its Ember cost, plus any former Cores cost, returned into Ember) so a gap cannot skip a level. The old keys are removed.

## Research tab (Mastery)

A separate **Research** screen (from the pause menu), independent of the **Research Bay** (the Bay was overhauled in 1.3.10; Mastery keeps its own 2 slots and unlock). Data: `core/ResearchTabDefinitions.kt`.

- **Unlock:** only when **every** Assault, Shield and Vault workshop upgrade is at its max permanent level. Until then the screen and menu button show progress, e.g. `Max all Workshop upgrades: 27/32`.
- **Cost:** Ember, paid up front when a level starts. Costs escalate per level and stay finite at every level.
- **Time:** real wall-clock durations, from hours up to days (capped at 14 days per level), persisted in the save, and they keep running while the app is closed. The Research tab has its **own 2 slots**.
- **Naming:** every item is a "Mastery" so it can't be confused with Research Bay's "Health Research".
- **Pipelines:** Strike / Health Mastery raise how much each level adds: `value(0) + (value(L) − value(0)) × (1 + mastery)`. Ember Gain Mastery multiplies Ember Gain (so all Ember income), Tribute Mastery multiplies Tribute (all cash income). Ceilings still hold: Heal 2.8% of max health/s, Barrier 90%.
- **Debug override:** unlock the Research tab, complete running Mastery research, set any Mastery level, max / reset all.

| Category | Item | Effect | Max | Ember cost (level L) | Duration (level L) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Assault | **Strike Mastery** | +2% to how much each Strike level adds (per mastery level) | 50 | 1e+15 × 1.45^L | 4 h × 1.10^L (max 14 days) |
| Assault | **Strike Rate Mastery** | +1% fire rate per level (no tower fire-rate ceiling any more) | 30 | 8e+14 × 1.45^L | 4 h × 1.12^L (max 14 days) |
| Assault | **Crit Chance Mastery** | +0.5% crit chance per level | 20 | 8e+14 × 1.50^L | 6 h × 1.12^L (max 14 days) |
| Assault | **Crit Factor Mastery** | +2% critical bonus per level | 50 | 8e+14 × 1.45^L | 4 h × 1.10^L (max 14 days) |
| Assault | **Super Crit Mastery** | +2% super crit bonus per level (deeper super crits) | 50 | 2e+15 × 1.45^L | 6 h × 1.10^L (max 14 days) |
| Shield | **Health Mastery** | +2% to how much each Health level adds (per mastery level) | 50 | 1e+15 × 1.45^L | 4 h × 1.10^L (max 14 days) |
| Shield | **Heal Mastery** | +2% Heal per level (2.8% max health/s ceiling still applies) | 50 | 8e+14 × 1.45^L | 4 h × 1.10^L (max 14 days) |
| Shield | **Barrier Mastery** | +0.2% Barrier per level, past the 75% workshop cap (hard cap 90%) | 25 | 1e+15 × 1.50^L | 6 h × 1.12^L (max 14 days) |
| Shield | **Emberplate Mastery** | +2% Emberplate per level | 50 | 8e+14 × 1.45^L | 4 h × 1.10^L (max 14 days) |
| Vault | **Ember Gain Mastery** | +3% ALL Ember income per level (multiplies Ember Gain) | 50 | 1.5e+15 × 1.45^L | 6 h × 1.10^L (max 14 days) |
| Vault | **Tribute Mastery** | +3% ALL cash income per level (multiplies Tribute) | 50 | 1e+15 × 1.45^L | 4 h × 1.10^L (max 14 days) |
| Vault | **Interest Per Wave Mastery** | +0.1% interest per level past the 10% cap, and +5% interest ceiling per level | 20 | 1e+15 × 1.50^L | 6 h × 1.12^L (max 14 days) |
| Vault | **D-Wave Mastery** | Degraded enemies can drop +1 more wave per level | 10 | 3e+15 × 1.70^L | 12 h × 1.15^L (max 14 days) |

## Ancients and Mithril

### Mithril
A premium currency used only for Ancients (shown in every screen header). Sources:
- **In-app purchase** (consumable Mithril Crates): `mithril_crate_1` 75 Mithril + 250 Diamonds ($9.99), `mithril_crate_2` 160 + 550 ($19.99), `mithril_crate_3` 250 + 850 ($29.99), `mithril_crate_4` 625 + 1,250 ($59.99), `mithril_crate_5` 1,100 + 1,750 ($99.99). Mithril and bonus Diamonds are granted together under the same purchase-token check. The Store shows Play's formatted price (`ProductDetails.oneTimePurchaseOfferDetails.formattedPrice`, fallback to the suggested price). On a PURCHASED update the Mithril and bonus Diamonds are granted **first** (idempotent by purchase token, `StonePacks.grantCrate`, the last 500 tokens are kept in the save), the save is persisted, then the purchase is consumed with `consumePurchase` (consumeAsync). Unconsumed packs found by `queryPurchasesAsync` on start/restore are finished the same way and can never grant twice. The five multiplier packs stay non-consumable and are only acknowledged.
- **Game events** (`core/GameEvents.kt`, data-driven). Once-only awards are keyed and persisted in `SaveData.awardedEvents`; a toast "Mithril +N" shows when Mithril is earned.

| Event | Mithril | Once? |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Clearing a multiple of 100 waves in a run (reaching wave 101, 201, …) | 1 | every time (repeatable; 50 per 5,000 waves). Independent of stage and Boss Frequency. |
| Best wave crosses each multiple of 100 (100, 200, …) | 10 each | once per multiple (`wave:N`); unbounded |
| Stage Mithril milestones (the same 24 waves as the Diamond/Ember milestones, waves 10 … 20,000 on that stage) | Stage 1: 6,022 total (1,500 by wave 10,000) … Stage 5: 18,066 total. See the table under [Stages](#stages). | once per stage+wave (`mithril:stage:S:wW`) |
| Stage cleared (all 24 milestones) | 100 × stage | once per stage (`stageclear:S`) |
| Achievement: First run | 5 | once |
| Achievement: First Boss | 10 | once |
| Achievement: Reach wave 50 | 15 | once |
| Achievement: Unlock Stage 2 | 25 | once |
| Achievement: Unlock an Ancient | 10 | once |
| Achievement: Max every Workshop upgrade | 250 | once |

**One-time play totals** (unchanged; not farmable):

| Source | Mithril |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Stage Mithril milestones (the same 24 waves as the Diamond/Ember milestones, waves 10 … 20,000 on that stage) | Stage 1: 6,022 total (1,500 by wave 10,000) … Stage 5: 18,066 total. See the table under [Stages](#stages). | once per stage+wave (`mithril:stage:S:wW`) |
| Stage clears (100 × stage, stages 1–5) | 1,500 |
| Achievements (5 + 10 + 15 + 25 + 10 + 250) | 315 |
| **Finite play total** | **7,737** |
| Best-wave milestones | 10 the first time best wave reaches each multiple of 100 (unbounded) |
| IAP Mithril Crates (consumable) | 75 / 160 / 250 / 625 / 1,100 Mithril, plus 250 / 550 / 850 / 1,250 / 1,750 bonus Diamonds (`mithril_crate_1` … `mithril_crate_5`) |

The only repeatable play source is the 1-per-100-waves clear award above. A Boss kill no longer grants Mithril (the First Boss achievement is still 10, once).

Mithril, unlocked Ancients, Ancient levels and awarded events survive Settings → Reset progress (Mithril can be bought with real money).

### Ancients
All tuning lives in **`core/Ancients.kt`**. The Ancients tab opens at best wave 20.

**Unlock cost by slot order** (whichever Ancient you unlock first costs 500, the second 1,000, …): 500, 1,000, 1,950, 3,100, 4,400, 5,650, 6,850, 7,750, 8,674 = **39,874 Mithril** for all nine playable Ancients (1.3.68 ladder; Requisition and Hive are the 8th and 9th slots). Ancients already unlocked stay unlocked. A Ancient must be unlocked before any of its stats can be upgraded. Each stat costs `round(base × growth^level)` Mithril per level and stops at its cap. Extra Watchfires (the Lights row) also cost Mithril. Damage values are multiples of the tower's current damage, and The Forge multiplier applies to Ancient damage because it scales tower damage. Smart Missiles and Inner Land Mines are retired (hidden; Mithril spent on them is refunded on load).

| Ancient | What it does | Stat 1 (L0 → cap; per-level cost; total) | Stat 2 | Stat 3 | Plus |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| **Ember Tower** | Temporary Ember and cash multiplier | Ember Multiplier: x2 → x15 (30 lv; 10 → 740 Mithril/lv, 5304 total) | Duration: 10.0s → 45.0s (35 lv; 8 → 1244 Mithril/lv, 8964 total) | Cooldown: 300.0s → 100.0s (20 lv; 12 → 383 Mithril/lv, 2239 total) | Ember Tower+: Every kill during the effect also pays +100% of its base Ember |
| **Ember Vortex** | Pulls enemies into a point and crushes them (x5 tower damage per second) | Size: 0.12 → 0.35 (23 lv; 10 → 262 Mithril/lv, 1837 total) | Duration: 6.0s → 20.0s (14 lv; 10 → 107 Mithril/lv, 592 total) | Cooldown: 200.0s → 50.0s (30 lv; 12 → 888 Mithril/lv, 6365 total) | Ember Vortex+: Crushing damage x5 and bosses are pulled in too |
| **Inferno Ring** | An expanding ring from the tower sweeps the whole field; each kill stores 25% of the victim's max HP into the wave | Damage: x3 → x12.0K (40 lv; 10 → 1657 Mithril/lv, 13423 total) | Quantity: 1 → 5 (4 lv; 60 → 480 Mithril/lv, 900 total) | Cooldown: 300.0s → 120.0s (18 lv; 12 → 353 Mithril/lv, 1902 total) | Inferno Ring+: Stored damage per kill x3 |
| **Watchfire** | Sweeping lights from the tower. Enemies in a light take multiplied damage from every source. Overlapping lights stack as mult^k. | Damage: x1.5 → x5 (30 lv; 10 → 949 Mithril/lv, 6473 total) | Angle: 30° → 120° (33 lv; 8 → 924 Mithril/lv, 6648 total) | Lights: 1 → 4 (3 lv; 100, 250, 625 Mithril; 975 total) | Watchfire+: Each cone is 30° wider |
| **Ashfall** | An ash-wind blanket drifts down over the field from the tower line, slowing every enemy inside the covered band | Duration: 5.0s → 20.0s (15 lv; 8 → 103 Mithril/lv, 578 total) | Slow: 20% → 70% (25 lv; 10 → 352 Mithril/lv, 2493 total) | Cooldown: 180.0s → 60.0s (24 lv; 10 → 304 Mithril/lv, 2141 total); Coverage: 20% → 60% of the field (20 lv, +2%/lv; 10 → 232 Mithril/lv, 1466 total) | Ashfall+: Enemies inside the covered band take +50% damage |
| **Firechain** | Tower hits have a chance to arc lightning through nearby enemies | Damage: x4 → x6.00K (40 lv; 10 → 1657 Mithril/lv, 13423 total) | Quantity: 2 → 8 (6 lv; 40 → 419 Mithril/lv, 1051 total) | Chance: 5% → 30% (25 lv; 12 → 423 Mithril/lv, 2992 total) | Firechain+: +10% chance and chain damage x2 |
| **Magma Pool** | A molten lava blanket spreads up the field from the tower line (35% of the field at Damage L0, up to 85% at L30). Tower hits on enemies inside the lava deal multiplied damage. While the lava is on the field, mob kills pay +25% Tribute and Ember × the Ember Multiplier | Damage: x9.70 → x780 (L22) → x8,364.77 (30 lv; 10 → 949 Mithril/lv, 6473 total) | Duration: 5.0s → 20.0s (15 lv; 10 → 128 Mithril/lv, 720 total) | Cooldown: 120.0s → 40.0s (20 lv; 10 → 319 Mithril/lv, 1866 total); Ember Multiplier: x1.0 → x4.0 (30 lv, +0.1×/lv; 10 → 740 Mithril/lv, 5304 total) | Magma Pool+: Enemies inside the lava take +50% burn damage from tower hits |
| **Requisition** | While active, siphons bonus cash from every mob death (the death pays x Cash Siphon in total) | Cash Siphon: x1.5 → x12 (30 lv; 10 → 740 Mithril/lv, 5304 total) | Duration: 30.0s → 60.0s (30 lv; 8 → 1583 Mithril/lv, 9458 total) | Cooldown: 300.0s → 60.0s (24 lv; 12 → 365 Mithril/lv, 2569 total) | Requisition+: Every 10th mob death while active pays a burst of bonus cash equal to its siphoned cash |
| **Hive** | While active, stationary drones on the field shoot random non-boss mobs and turn them into friendly units that hunt and attack enemy mobs (3x tower damage per contact hit, 4 hits each) | Drones: 2 → 20 (18 lv; 30 → 4929 Mithril/lv, 18928 total) | Duration: 30.0s → 60.0s (30 lv; 8 → 1583 Mithril/lv, 9458 total) | Cooldown: 300.0s → 60.0s (24 lv; 12 → 365 Mithril/lv, 2569 total) | Hive+: Each friendly unit explodes on its final hit for area splash damage |

Damage stats of Inferno Ring and Firechain grow geometrically (each level ×constant), so they span 3x → 12,000x and 4x → 6,000x. Magma Pool's Damage stat follows a custom three-phase table instead (see below). Watchfire's Damage stat is also geometric (×1.5 → ×5) but is a multiplier on other damage, not its own hits. Seven Ancients fire on their Cooldown stat (shown as pips above the in-run bar; Requisition shows as "Req"); Firechain has no cooldown and triggers on tower hits (Chance stat), and Watchfire is always on.

**Watchfire** (display name lives in one constant, `AncientNames.LIGHTHOUSE`, so the save key stays `LIGHTHOUSE`). The unlock itself grants 1 light; the Lights stat buys up to 3 more with Mithril (100, then 250, then 625) for a cap of 4, shown as `Lights 1 / 4`. Each light is a cone of Angle 30° → 120° that slowly sweeps from the tower (the four lights are evenly spaced and use different sweep speeds). Enemies inside a cone take the shared Damage multiplier (×1.5 → ×5, geometric) on **all** incoming damage (tower shots and other Ancients), stacked with Ashfall+ ×1.5 when both apply. Overlapping cones stack **multiplicatively**: an enemy in *k* cones takes mult^k (at max, two overlapping lights are ×25, three ×125). The result is clamped to a finite range (never NaN or infinite). Watchfire+ adds 30° to each cone (capped at 360°).

**Watchfire Convergence** (Research Bay, MAIN, 1 level, 8 million Ember, 48 hours). Gated on best wave 80 and owning all 4 Watchfires. When complete, every light covers the entire field, so 4 lights at max Damage multiply every enemy by 5⁴ = **625**.

**Magma Pool (1.3.68 lava amplification zone).** Magma Pool no longer deals passive tick damage. While it is active, a molten lava blanket covers the field from the tower line upward: 35% of the field at Damage L0, rising evenly to 85% at Damage L30. Tower hits (and their bounces) on enemies standing in the lava deal × the Damage multiplier. The Damage stat has 30 levels and follows a custom three-phase curve: a strong early hook (L0 x9.70, L1 x18.40, L2 x31.20, L3 x49.50, L4 x74.80), a steady climb to exactly **x780** at L22, and an endgame rocket to exactly **x8,364.77** at L30. Its 4th stat, **Ember Multiplier**, runs x1.0 → x4.0 over 30 levels (+0.1× per level) and multiplies the Ember from mob kills while the lava is on the field; kills during that time also pay **+25% Tribute**. The Mithril Cooldown stays 120 s → 40 s (20 levels). **Magma Pool Cooldown Research** (Research Bay, Core group, 15 levels, -2 s per level, best wave 20 and Magma Pool unlocked) cuts up to 30 s more, so a maxed Mithril Cooldown plus maxed research gives a **10 s** cooldown. **Magma Pool+** makes enemies inside the lava take +50% burn damage from tower hits (the lava multiplier × 1.5); it no longer slows. Saves from before 1.3.68 load unchanged: the new 4th stat starts at L0, and an old Damage level above 30 counts as L30.

**Ashfall (1.3.68 top-down coverage).** Because enemies come down from the top, Ashfall is no longer a circle around the tower. It is an ash-wind blanket across the full width of the field, reaching up from the tower line over its Coverage share of the field. Every enemy inside that band is slowed, and with Ashfall+ takes +50% damage. The new 4th stat **Coverage** runs 20% at L0 → 60% at L20 (+2% per level). **Ashfall Coverage Research** (Research Bay, Core group, 10 levels, +2.5% per level, best wave 20 and Ashfall unlocked) adds up to +25%, so maxed Coverage plus maxed research covers **85%** of the field. It is drawn simply: a faint warm tint, a soft top edge and a few subtle drifting wind streaks. Older saves load with Coverage at L0 (20%).

**Firechain links.** When Firechain procs, fiery jagged arcs link each chained enemy to the next (ember-orange outer stroke, warm cream core) for about 0.32 s.

**Ancients tab (1.3.68).** A locked Ancient shows its name only inside its unlock tile: there is no heading above the tile and no "(locked)" text. Its unlock button shows the Mithril unlock price (for example `500 Mithril`) instead of `Lv 0 / 1`. A not-yet-owned Ancient Plus button likewise shows its Mithril price. An unlocked Ancient keeps its heading above its stat tiles.

**Requisition and Hive (long-haul Ancients).** Both start at 30 s uptime and a 300 s cooldown. Mithril raises Duration to 60 s (30 levels, +1 s each) and cuts Cooldown to 60 s (24 levels, -10 s each). Four Research Bay lines (Core group, best wave 20, each needs its Ancient unlocked) go further:
- **Requisition Duration Research** and **Hive Duration Research**: 12 levels, +5 s uptime each (+60 s at 12), so a maxed 60 s Duration becomes **120 s (2 minutes)**.
- **Requisition Cooldown Research** and **Hive Cooldown Research**: 10 levels, -2 s cooldown each (-20 s at 10), so a maxed 60 s Cooldown becomes **40 s**.
Uptime is capped at 120 s and cooldown never drops below 40 s. Hive's Drones stat puts 2 drones on the field at L0 and adds one per level up to 20 at L18; drones stay in place, spread over the upper and middle field. Converted friendly units keep the look of the mob they came from with a warm-gold ring, chase the nearest enemy and hit it on contact; bosses are never converted. Saves made with the earlier seven Ancients load unchanged: unlocked weapons, stat levels, Plus abilities and Mithril are kept, the next unlock is priced as the 8th slot, and Plus abilities wait until all nine are unlocked (already owned Plus abilities stay on).

**Ancient Plus.** After **all nine** playable Ancients are unlocked, each one gets a Plus ability (listed in the Plus column above), purchasable in **any order**. The price depends only on how many Plus abilities you already own:

| Plus # (any Ancient) | Mithril |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 500 |
| 2 | 750 |
| 3 | 1,000 |
| 4 | 1,500 |
| 5 | 2,000 |
| 6 | 2,500 |
| 7 | 3,000 |
| 8 | 3,500 |
| 9 | 4,000 |

All nine cost 18,750 Mithril.

**Save migration (v5 → v6).** The old Diamond Ancients (Ember Nova, Frost Lattice, Chain Arc, Gravity Well) are removed. Every Diamond spent on them is refunded: unlock 20, then 8 + 6k for each level k → k+1 (e.g. level 3 = 20 + 14 + 20 = 54 Diamonds).

## Stages

All stage tuning lives in **`app/src/main/java/com/toasteralley/emberwatch/core/StageDefinitions.kt`**. These are the formulas behind the table:

The initial build ships **5 stages** (`StageDefinitions.STAGE_COUNT = 5`). **25 stages are planned, released over time**; the formulas below already cover them, so each release only raises the constant. Wave **20,000 is each stage's final milestone, not a limit**: waves continue endlessly after it.

| | Formula | Stage 1 | Stage 2 | Stage 3 | Stage 4 | Stage 5 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Unlock (waves cleared in previous stage) | 100 after stages 1–10, 200 after 11–15, 300 after 16–20, 1,000 after 21–24 | — | 100 | 100 | 100 | 100 |
| Final milestone (full rewards) at wave | 20,000 on every stage; waves continue after it | 20,000 | 20,000 | 20,000 | 20,000 | 20,000 |
| Mob HP | product of 0.85 × hpScale(unlock wave)/6 | ×1 | ×1,629 | ×2.65M | ×4.32B | ×7.04T |
| Mob damage | product of 0.85 × damageScale(unlock wave)/4 | ×1 | ×55.5 | ×3,079 | ×170,872 | ×9.48M |
| Mob speed | 1 + 0.03 × (n−1) | ×1.00 | ×1.03 | ×1.06 | ×1.09 | ×1.12 |
| Ember reward multiplier (`REWARD_MULTIPLIER`) | table (was 2.2^(n−1) = ×1 / ×2.2 / ×4.84 / ×10.648 / ×23.4256) | ×1.6 | ×2.9 | ×4.1 | ×5.8 | ×7.9 |

Saves that selected or unlocked a stage above 5 (from the 24-stage 1.2.0 build) are clamped to Stage 5 on load; per-stage progress above 5 is kept for the later update.

**Per-wave enemy scaling (all stages).** Base HP `6 × w^1.6087 × 1.0015147^(w−1)` (Stage 1 wave 20,000 ≈ 697 quintillion) and base damage `4 × w^0.8946 × 1.0005916^(w−1)` (Stage 1 wave 20,000 ≈ 3.86 billion) (then ×0.12 enemy damage scale), multiplied by the stage's cumulative step: wave 1 of stage N+1 is 85% of stage N at its unlock wave (`StageDefinitions.STAGE_CONTINUITY`), i.e. ×1,629 HP / ×55.5 damage per stage on stages 1–10, ×5,780 / ×109.4 on 11–15, ×12,909 / ×166.8 on 16–20 and ×258,339 / ×741.0 on 21–24. Bosses have ×30 × (1 + w/100) HP (≈ ×6,000 at wave 20,000) with a 50% shield, and ×25 damage. There is no wave cap; values are clamped to `Double.MAX_VALUE` so they never become Infinity or NaN. **Past wave 20,000, enemy health and damage double every 50 waves** on every stage: `scale(w) = scale(20,000) × 2^((w − 20,000) / 50)`, smooth per wave, replacing the old growth there (`WaveRules.HELL_START_WAVE`, `HELL_DOUBLE_EVERY_WAVES`). Waves 1 to 20,000 are unchanged, the boss keeps its extra ×(1 + w/100) health, and the ×0.12 enemy damage scale, Ember, Cash and the 100-mob cap are unchanged. Because the doubling is so steep, values reach `Double.MAX_VALUE` around waves 65,000–70,000 (Stage 1: boss health at wave 67,024, basic-mob health at 67,739, basic-mob damage at 69,608); products, shields, health + shield sums, Counterfire, Drain and damage stats are clamped the same way.

Anchor (1.3.25 enemies, unchanged): the Stage 25 wave 20,000 boss has about 4.1 quintillion HP (plus the 50% shield) and hits for about 10 trillion. Since 1.3.26 a fully researched tower has about 1.04 trillion damage per shot (the 1.3.24 curve / 200) and ~20.5 quadrillion health, so the boss takes about 6 million uncrit hits, or about **14.5 seconds** at 1,500 shots/s with average crit (×275). It takes about 1/2000 of the tower's health per boss hit before Barrier and Plating. `StageScalingCeilingTest` checks this.

| Boss at wave 20,000 | Stage 1 | Stage 5 | Stage 10 | Stage 25 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Health | 693 thousand | 42 million | 7.1 billion | 4.1 quintillion |
| Damage per hit | 162 | 5,130 | 385 thousand | 10.2 trillion |

All 25 planned stages are defined by these formulas (`StageDefinitions.planned(n)`); 5 are released. The wave-1-to-unlock-wave continuity (85%) is checked for all 24 steps by `StageScalingCeilingTest`.

**Milestone rewards (per stage).** Every stage has **24 milestones**, on the same waves for Diamonds, Ember, the permanent Ember bonus and Mithril: 20 front-loaded milestones at waves 10, 20, 35, 50, 75, 100, 150, 200, 300, 500, 750, 1,000, 1,500, 2,000, 3,000, 4,000, 5,000, 6,500, 8,000 and 10,000, then one every 2,500 waves at 12,500, 15,000, 17,500 and **20,000**. Every Workshop unlock-gate wave (20 … 20,000) is one of these milestones. The 20,000 milestone completes that stage's rewards; the run keeps going afterwards with no wave limit.

Stage 1 Diamonds: 50 at wave 10, 100 at wave 20, 250 at wave 100, 600 at wave 500 and 4,000 at wave 10,000, then 6,000 at wave 12,500, 8,000 at wave 15,000, 10,000 at wave 17,500 and 20,000 at wave 20,000. Stage 1 Ember anchors: wave 10 = 20,000, wave 20 = 40,000, wave 50 = 100,000, wave 100 = 250,000. After wave 10,000, Ember and Mithril escalate: 12,500 pays ×2 of wave 10,000, 15,000 ×2 of 12,500, 17,500 ×2 of 15,000 and 20,000 ×3 of 17,500 (×24 of wave 10,000). Stage 1 wave 20,000 pays 20,000 Diamonds and 2,642,448,000 Ember.

| Wave | 10 | 20 | 35 | 50 | 75 | 100 | 150 | 200 | 300 | 500 | 750 | 1,000 | 1,500 | 2,000 | 3,000 | 4,000 | 5,000 | 6,500 | 8,000 | 10,000 | 12,500 | 15,000 | 17,500 | **20,000** | Total |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Diamonds (Stage 1) | 50 | 100 | 125 | 150 | 200 | 250 | 325 | 400 | 500 | 600 | 800 | 1,000 | 1,250 | 1,500 | 1,800 | 2,150 | 2,500 | 3,000 | 3,500 | 4,000 | 6,000 | 8,000 | 10,000 | 20,000 | **68,200** |
| Ember (Stage 1) | 20,000 | 40,000 | 70,000 | 100,000 | 171,000 | 250,000 | 427,000 | 625,000 | 1,068,000 | 2,099,000 | 3,587,000 | 5,246,000 | 8,967,000 | 13,116,000 | 22,418,000 | 32,791,000 | 44,041,000 | 62,299,000 | 81,976,000 | 110,102,000 | 220,204,000 | 440,408,000 | 880,816,000 | 2,642,448,000 | **4,573,289,000** |
| Permanent Ember bonus | – | – | – | – | – | – | – | +1% | – | +1% | – | +1% | – | +2% | – | – | +2% | – | – | +2% | – | +2% | – | +3% | ×1.149 |

- Diamond and Ember rewards scale by ×(1 + 0.5 × (n−1)) per stage, so Stage 5 pays 3x.
- Ember bonuses are permanent, multiply together and apply on every stage. They stay on the same waves and values as before, so the extra milestones add no bonus: ×1.149 per completed stage and about ×2.00 if you complete all 5.
- Rewards are paid in order, once each, when a run ends: the stage records waves *cleared* (the wave you were on when the wall fell doesn't count).
**Mithril milestones (per stage).** Uses the same 24 waves as the Diamond/Ember table above. Paid once the first time that stage's best *cleared* wave reaches each wave (the wave you die on does not count). The old flat award of 5 × stage Mithril on each Diamond/Ember milestone is retired.

Stage 1 pays no Mithril before wave 50 (waves 10, 20 and 35 pay 0). Wave 50 pays 50 and wave 100 pays 150 (cumulative 200), so wave 75 pays 0. From wave 150 to wave 10,000 Mithril climbs smoothly. Cumulative Stage 1 Mithril reaches exactly **500 at wave 500** (Ancient #1) and exactly **1,500 at wave 10,000** (Ancient #2: 500 + 1,000). After wave 10,000 Mithril follows the ×2, ×2, ×2, ×3 escalation. Other stages scale by ×(1 + 0.5 × (n−1)), for all 25 planned stages.

| Wave | 10 | 20 | 35 | 50 | 75 | 100 | 150 | 200 | 300 | 500 | 750 | 1,000 | 1,500 | 2,000 | 3,000 | 4,000 | 5,000 | 6,500 | 8,000 | 10,000 | 12,500 | 15,000 | 17,500 | **20,000** | Total |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Stage 1 | 0 | 0 | 0 | 50 | 0 | 150 | 69 | 74 | 77 | 80 | 83 | 87 | 90 | 94 | 97 | 101 | 105 | 110 | 114 | 119 | 238 | 476 | 952 | 2,856 | **6,022** |
| Stage 2 | 0 | 0 | 0 | 75 | 0 | 225 | 103 | 111 | 115 | 120 | 124 | 130 | 135 | 141 | 145 | 151 | 157 | 165 | 171 | 178 | 357 | 714 | 1,428 | 4,284 | **9,029** |
| Stage 3 | 0 | 0 | 0 | 100 | 0 | 300 | 138 | 148 | 154 | 160 | 166 | 174 | 180 | 188 | 194 | 202 | 210 | 220 | 228 | 238 | 476 | 952 | 1,904 | 5,712 | **12,044** |
| Stage 4 | 0 | 0 | 0 | 125 | 0 | 375 | 172 | 185 | 192 | 200 | 207 | 217 | 225 | 235 | 242 | 252 | 262 | 275 | 285 | 297 | 595 | 1,190 | 2,380 | 7,140 | **15,051** |
| Stage 5 | 0 | 0 | 0 | 150 | 0 | 450 | 207 | 222 | 231 | 240 | 249 | 261 | 270 | 282 | 291 | 303 | 315 | 330 | 342 | 357 | 714 | 1,428 | 2,856 | 8,568 | **18,066** |

Cumulative Stage 1 Mithril: wave 100 = 200, wave 500 = 500, wave 10,000 = 1,500, wave 12,500 = 1,738, wave 15,000 = 2,214, wave 17,500 = 3,166, wave 20,000 = 6,022.

**Existing saves (save version 14).** `stageMilestonesClaimed` is an index into the milestone list, so saves from the old 11-milestone ladder are realigned on load: the new index is the number of new milestones up to the last old milestone already paid. Milestones added by the new ladder up to that point are paid once during the migration; old milestones that were reached but not yet claimed stay unpaid and are paid normally. The permanent Ember bonus is unchanged. For Mithril, each stage is credited max(0, new-ladder total already reached − Mithril the old 12-wave table already paid for that stage), or minus the old flat 5 × stage awards if the save never went through that table. Nothing is clawed back, and the marker `migration:milestoneLadderV14` keeps this one-time. Keys `mithril:stage:S:wW` still make later payments idempotent. The Milestones link under the main-menu stage selector shows both tables.

- The menu gates (Workshop crit at wave 5, Perks 15, Ancient 20, The Forge 30, research gates) still use your best wave reached on any stage.

**Save migration (v1 → v2).**
- Old difficulty tier *N* becomes Stage *N*, and every tier you had unlocked stays unlocked as a stage.
- Your old best wave becomes your Stage 1 progress, and any Stage 1 milestones you've already passed are paid out on migration.
- The selected tier carries over as the selected stage.
- Diamonds already earned are kept.

## Roadmap: The Forge cap releases
`Enhancement.ENHANCEMENT_CAP` in `core/Progression.kt` is the only thing that changes per release. The formula is defined for every level, so raising the cap needs no save migration. Mob tiers unlock by wave, not by The Forge level.

| Release | Cap | Effect |
|---------|-----|--------|
| 1.1 (this) | 1,000 | common + mid mobs only |
| next | 2,000 | dangerous shapes start appearing at L1,001 |
| then | 3,000 → 4,000 → 5,000 | |
| after that | 6,000+ | boss-level and yin-yang join at L5,001 |
| long-term | toward 100,000 via periodic updates | |

Before each cap bump, re-check the cost curve (`Enhancement.cost`) against the Ember income at that stage.

## Tests
`./gradlew testDebugUnitTest` covers:
- 1.3.20: Workshop Strike is the 1.3.19 formula at every level (≈1.60e56 at L10,000); Health is 20× Strike through L9990 (L0 = 200, L10,000 ≈ 1.90e59 after last-ten jumps); Ancients were retitled (seven playable: Gilded Flame, Ember Vortex, Inferno Ring, Watchfire, Ashfall, Firechain, Magma Pool); Smart Missiles and Inner Land Mines are retired with a Mithril refund (save v12); Watchfire is up to 4 sweeping cones with multiplicative stacking and Watchfire Convergence (5⁴ = 625 at max); Magma Pool is lava; the home stack sits slightly above centre, Best wave is just the count, milestones open a full-screen ledger, and the stage card slides horizontally; the tower is a hollow ring at `worldH - 0.11`
- 1.3.19: in-run Cash bar is silent when a tap or hold cannot afford a level; random spawns (mobs and bosses) have y at or above the vertical midline and mostly come from the top edge; base Range is 0.25 of field height and grows with upgrades; shots do not travel or hit past range; in-run hold is 60/s after 250 ms (workshop/research stay 50/s); Slagmelt and Splash values keep growing past the old 200%/100% enhancement ceilings; Chain Barrage caps at 49 (50 targets) with workshop Ember ×1.5 from L31 and unchanged Cash costs
- 1.3.18: Ember Gain workshop/in-run cap is a hard 1,000 with `max(1 + 0.03·L, 100^(L/1000))` exactly ×100 at L1000, monotonic, no level weaker than the 1.3.17 linear formula, Ember/Cash costs unchanged through L200; Ember Gain Research is retired and ignored (workshop levels >1000 clamp to 1000; other Research Bay lines untouched)
- 1.3.17: Research Bay and Mastery line buttons show only `Lv N / max` (no `+`, no Ember cost) with time kept in the row, locked lines dimmed, unaffordable rows tappable; every Management Override Unlock row toggles to Lock and back, persists, and reverts cleanly; upgrade rows show only name + current value + level button; the bounce chance line and Super Crit retired from the ASSAULT shop (Ricochet, Echo Reach and Flashpoint already existed)
- 1.3.16: radial seek (spawns on all four sides, straight charge unaffected by scrambled spawn coordinates), contact damage and the 1 s / 1.5 s cooldowns, no kamikaze, radial knockback, Inferno Ring, the splash + split ConcurrentModification regression, Strike Rate curve values and the 1000/s cap, batched fire (no projectile objects, DPS ≈ 1000 × per-shot damage), the 10,000-tick / 200-enemy perf test, Run shop cells at cash 0 / low / rich / maxed (no `+`, no `→`, no cost, `Lv N / max`), `Lv` counting 1, 2, 3 at x1 on every row, hold-to-repeat cadence and stop conditions on a fake clock (250 ms, 20 ms, maxed, broke with one toast, release, drag off, catch-up, haptic throttle), real touch holds on Workshop / The Forge / Research rows, the Research Bay listing every line on a fresh / reset / mid-progress save, and the Overdrive lines (×100 exactly at L1000, effect only after completion, caps, exact 24 h / 100 d time sums, `addLevels` extending a batch)
- Ghost Garrison: locked / toggled-off / unlocked gating of the pause, the 30 min to unlimited limits and the pause when they run out, toggle and level persistence (old saves load ON), Research Bay flow and wave-12 gate, the engine advancing while the host owns it (fake clock and a real thread), Auto Restart in the background (same stage, settled once, History), the game screen parking and re-adopting a run, manifest service type and permissions, and the notification
- The Forge formula (2.0 at L10, 100 at L1000, monotonic, milestone jumps), the cap of 1,000, and a cost curve that stays finite and increasing through L6000
- the enemy pool per wave at the boundaries 499/500/749/750/899/900, Spiral never in the pool, the engine honouring the pool, veteran traits, and finite HP at stage 24's last wave
- the Boss being bigger than the largest normal mob (any size tier), slower and tankier, and its reward going into the banked Ember
- Research tab (Mastery): locked until all workshop upgrades are maxed at their base cap (with progress text), fake-clock timers and its own 2 slots, Mastery effects applied in the damage / health / crit / Barrier / Plating / Ember / cash / interest / degrade pipelines with ceilings kept, costs monotonic and finite
- stages: exactly 5 stages with the formula values, saves above Stage 5 clamping to 5, Stage 2 unlocking after clearing 100 (unlock waves 100 / 200 / 300 / 1,000 for all 25 planned stages), every stage completing its rewards at the wave-20,000 final milestone with endless waves after it (no cap), `StageScalingCeilingTest` (Stage 25 wave 20,000 boss takes a fully researched tower about 14.5 s with average crit at 1,500 shots/s; fully researched damage / health / plating / crit / super crit ≈ 1.04e12 / 2.05e16 / 6e12 / ×50 / ×10; finite values at wave 100,000 and beyond), milestones paid once along the way, stage multipliers
- save migration v1 → v2, v2 → v3 (old six workshop stats into the new tabs), v3 → v4 (Shield renames, clamping to new max levels), clamp-on-load and v1 → current
- Workshop tabs: ASSAULT 20, SHIELD 19, VAULT 16 (the third tab stays named VAULT), no retired labels, cost curves monotonic and finite to max and to the Research Bay effective cap, L0 of split/new upgrades equals previous behaviour, every upgrade has a matching 10-level Research Bay line that raises the cap, v10 merging bounty+cores into Ember 1:1 and keeping diamonds as diamonds (the later legacy gems key still loads), renaming stones→mithril (old JSON keys still load)
- permanent + in-run levels stacking, gates and max level in-run, permanent Ember purchases
- Free Assault/Shield/Vault chance applied (and only to its own tab)
- D-Wave lowering the stat wave (and HP) while rewards stay at the current wave
- Ember Gain in the Ember pipeline and Tribute in the cash pipeline
- Last Stand (0 at L0, ~30% at max, leaves 1% HP), the Fortification absorbing damage before the tower, the Plating floor (since removed: Emberplate can block a hit fully) and Counterfire, Rekindle Cap capping Recovery
- Assault max levels and caps (Strike uncapped, Strike Rate uncapped, Strike Distance 90 = 1.0 × worldH (0.25 × worldH at L0), Chain Barrage 49 = 50 targets, Ricochet bounce chance 60, Super Crit 95); Ember Gain 1000 = ×100; retired lines (Crit Chance, Crit Factor, the older Chain Barrage, Firestorm, Slagmelt and Ricochet chance lines, Super Crit) still load and apply, exact cost curves below the softening thresholds, batched fire above 60/s
- Health (bent curve, ≈995M at L10,000, unchanged in 1.3.26) and Strike (bent curve / 200 from L1000, ≈50.1K at L10,000, L0 still 10), Research Bay lines ×2 at L11,000, Heal (= 1% of Health at the same level, scaled by research, capped at 2.8% of max HP/s in stats and in the engine) and Plating (1e10 at L10,000, ~6e12 fully researched) curves: monotonic, finite to L10,000 (and at Research Bay levels), finite costs
- no retired Shield label in any upgrade label, description, value text or research name
- number formatting (K/M/B/T/aa…/zz, rounding edges, ∞)
- boss reward scaling
- 20 shapes with no forbidden ones, combo counts (≥ 2,000 base, ≥ 5,000 with extras) and tier ranking
- cost curves
- Ember-multiplier stacking (all packs = 360x, times research × The Forge) and v9 dropping a leftover rewarded-boost field harmlessly
- Main menu has exactly one visible Battle button; the in-run pause menu opens Workshop, Research Bay, Research, Ancients, Perks, The Forge, Store and Settings (and has the six-tab bar, including Research) and leaves the run paused
- research timers on a fake clock, plus gates, slots and bypass
- Instant Ember conversion into fire rate and instant hits
- Startup robustness (Robolectric, real activities + real resources + real `EmberwatchApp.onCreate`): a fresh install, v1 / v5 / v6 saves (including a v6 save with a stored speed index of 1, 2 or 3, i.e. the old 2x / 3x / 5x slots, which always becomes 1x), unknown research keys, and corrupt JSON all load and launch the main menu, every list screen and the game screen within a timeout
- Game speeds: the cycle with all 14 researched is exactly 1, 2, …, 15 and wraps to 1; every prefix of the chain cycles through exactly its unlocked speeds; the per-frame step budget stops a slow frame spiralling
- Game Speed: one 14-level Research Bay project (L1 = 2x … L14 = 15x) with exact per-level durations (including 8x = 10.5 days), escalating costs, only one level at a time, the button cycling 1..k+1 at level k and 1..15 at L14 (wrapping to 1), an invalid saved index falling back to 1x, 15x step counts, v6 → v7 not granting the old free 2x/3x/5x, and v7 → v8 folding old per-speed keys into the contiguous level (in-progress next-tier time kept; a gapped timer refunded)
- the debug gate: closed when `!DEBUG`, and the secret-gesture timing
- Ancients: seven playable Ancients with three stats, unlock costs 5 … 1700 summing to 3,805 and priced by slot order, no upgrade before unlock, stat costs escalating and capped, damage ranges (Inferno Ring 3 → 12,000x, Firechain 4 → 6,000x, Magma Pool 8 → 8,000x, Watchfire 1.5 → 5x, angle 30 → 120°, Lights 1 → 4), Plus locked until all seven then any order with escalating prices, Watchfire cone stacking and Convergence ×625, retired Smart Missiles / Inner Land Mines refunded on v12 load and absent from the UI
- Watchfire stacking: overlapping cones multiply (mult^k), 4 lights + Convergence at max Damage = 625 everywhere, Lights purchase cap 4 and Mithril costs, in/out of cone, no overflow / NaN
- every Ancient firing at cap in the engine without NaN, and the debug trigger
- Mithril: IAP ids (`stones_*` unchanged), consumable grant once per purchase token, event awards once (best-wave milestones, stage milestones, stage clear, achievements); farmable rate is 1 Mithril per 100 waves cleared in a run (50 per 5,000), independent of Boss Frequency; boss kills no longer pay Mithril
- save migration v5 → v6 refunding the Diamonds spent on the removed Ancients (and not refunding twice)
- simulation smoke tests: a fresh run falls, upgraded runs go further, and god mode runs endless waves from wave 990
- Research Bay overhaul: 72 lines / 2,889 levels (including Auto Restart, Ghost Garrison, Chrono Leap, Rift Odds and Watchfire Convergence), five Diamond slots, rush and auto-research, Mind of the Flame / Discount, v11 migration (Research Bay lines, Bay Expansion refund), v12 Mithril refund for retired Ancients
- Boss Frequency intervals, Mithril scarcity (1 per 100 waves, no Mithril on boss kill), per-stage Mithril milestone tables and save settlement
- straight-line movement (dash/pause only on Heptagon, Chevron and Clover)
- the main-menu up/down stage selector (no wrap, locked stages disable Battle, selection persists), Settings pop-up and the ASSAULT / SHIELD / VAULT panels
- bulk buy (`BulkBuyTest`): x1/x10/x25/x50/x100/Max, affordability stop, cap stop, no overflow, closed-form cross-check, Workshop / Ancients / The Forge / Research (engine still supports research bulk; the Bay UI always uses x1), per-panel tier persistence
- shop buttons (`ShopButtonsTest`): every row of ASSAULT / SHIELD / VAULT / ANCIENTS / FORGE has a tappable button showing `Lv N / max` (or `MAX`; uncapped upgrades show just `Lv N`), no cost text, dimmed but tappable when unaffordable, on Home and in the pause overlay
- bottom bar (`ProgressionUiTest`): six tabs in order with icons (ASSAULT, SHIELD, VAULT, ANCIENTS, FORGE, RESEARCH), fits a 320 dp phone, every panel opens from Home and from the in-run pause overlay, The Forge panel (level, ×multiplier, buy with tiers); the bar spans the full window width on home and on the pause overlay
- home screen (`MainMenuReworkTest`): no tagline or global Best wave / Ember / Diamonds / Mithril / Ember multiplier line; `Reward multiplier ×N.N` under the stage name (including locked stages); stage info no longer repeats Ember x
- stage reward table (`StageTest`): multipliers are exactly ×1.6 / ×2.9 / ×4.1 / ×5.8 / ×7.9 and stack on shop Ember Gain (workshop and in-run)
- debug Reset All (`ProgressionResetTest`, `DebugResetAllTest`): confirm dialog; after reset every workshop / The Forge / Ancients row is level 0 and all research is 0; currencies, stages, slots, perks and Mastery are kept
- Auto Restart (`AutoRestartTest`, `AutoRestartGameTest`): delay table, unlock gating, toggle off prevents restart, countdown restarts on the same stage, Cancel / Restart now, History records every run, backgrounded restart with Live stats ON / OFF
- Chrono Leap / Rift Odds (`RiftLeapTest`): rank tables (max waves, chance, 1 h / 100 d), unlock when both ≥ 1, leap over a boss skips it and still pays ordinary wave Ember, landing exactly on a boss wave fights it, stage-cap clamp, largest-leap stat + lifetime fold, Chrono Leap maximum never falls and uses valid sizes only (L1 = 15, L100 = 150), tier shares 15 / 5 / 3 of opened rifts (seeded per-wave split about 23.33 / 50 / 16.67 / 10 at max ranks), unreached and partly reached tiers, no gap sizes, rolls never above the maximum, existing saves keep their ranks, tier toasts from the rolled size with the jumped count, wave 20,000 clamp toast, and skipped waves in all three tiers paying wave-end plus ordinary mob-kill Ember and Cash with Tribute and Ember Gain
- Stats: counters, persistence (no NaN, bounded history), Live stats pause/refresh, headless background runner, snapshot/recovery, all 11 sections and round-4 subgroups, Ember sources summing to total Ember, Robolectric panel tests

## Stats

A full-screen **Stats panel** (dark backdrop at about 90% opacity, so the game is faintly visible behind it) with tabs **This Run / Lifetime / History**. Open it with the small outlined chart icon next to pause, the **Stats** item in the pause menu, or the management override (debug builds; the debug main menu also has **Open Stats**). Close it with the X, back, or a swipe down from the top of the list.

Collapsible sections: Records, Combat, Enemies, Survival, Economy, Build Insight, Trends, Stage Comparison, Habits, Enemy Codex, Store & Ancients. Tap a run in History for its detail page with an outline line chart of wave-by-wave damage dealt, damage taken and health.

**Live stats** (Settings, saved, default ON)
- ON: the run keeps going behind the panel, which refreshes about twice a second. When the app is backgrounded the run keeps going on a background thread (same lock as the game loop, stopped and joined when you return, and the run state is saved on stop).
- OFF: opening the panel pauses the run and shows a snapshot; closing resumes it. Backgrounding pauses the run as before.

Design: counters are O(1) per event, aggregates and the panel report are computed lazily when the panel refreshes. Lifetime stats are additive inside save v11 (`lifetimeStats`, `liveStats`, `pendingLifetime`; missing keys read as 0), history keeps the last 10 runs and each run's wave graph is downsampled to at most 200 points, so the save stays bounded (about 25 KB after 200 long runs). Settings has **Reset statistics**. Code: `core/Stats.kt`, `core/StatsRuntime.kt`, `core/StatsReport.kt`, `ui/StatsPanel.kt`.


## License
MIT (see LICENSE).
