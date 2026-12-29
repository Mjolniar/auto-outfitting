# Patch notes

## 0.5.141 - 2026-12-29

- S-mods: Fixed the refit screen's Undo removing s-mods that an Optimal fit from the Autofit dialog had paid story points for. The ship is saved after such a fit.
- Crab Shack: Fixed Foul Machinery's automated points multiplier being applied a second time to AI cores Optimize fleet had looked at.
- Crab Shack: Eternal Vigil counts in the build score.
- Specialists: Fixed skill picks stopping after one skill when the last specialist had two or more open points.
- Refit screen buttons: Fixed the buttons turning off on Starsector 0.98a.
- Refit screen buttons: The button layout handles an Autofit button with no width.
- Panels: An error in a panel's button press or frame update is logged and the panel closes.
- Autofit dialog: Fixed Optimal previews running in one step for the rest of the session after another goal was picked while a preview ran.
- Autofit dialog: A preview left running by a closed dialog ends on game load.
- Autofit dialog: Fixed the Optimal goal removing a saved design of the same hull from the game's saved designs.
- Autofit: A failure in the game's own fit after a failed Optimal fit is logged.
- Fleet analysis: Fixed recommendations showing a doubled percent sign.
- Locks: Locks and s-mod wait timers of ships no longer owned are removed on game load.
- Upgrades: Planning finishes when a ship's build score has no value. That ship gets no upgrades by gain.
- Upgrades: An overclock story point is spent only when Extra System Reloaded recorded the level.
- AI cores: Cores taken off ships go to cargo when a ship's update fails during the move.
- Planning: An interrupt of the game thread does not end a planning slice early.
- Plan times: Stored timing values far from the defaults are replaced by the defaults on load.
- Starsector 0.98a: Systems that render a teleport copy are checked through their .system file. Polarized Armor adds no top speed.
- Data: Quoted 7 notes in jao_rules.csv that contained commas.

## 0.5.140 - 2026-12-16

- Ship systems: Fits count 121 more ship systems from the game and from mods, such as the SEEKER Time Splitter, the Tahlan drives and Yunru's Spear Charge.
- Ship systems: Fits count how long the Entropy Amplifier, Archon Tuning - Peakfire and the Knights of Ludd Fortress Flux Converter stay active from their own scripts.
- Ship systems: Phase cloaks used as a ship system count as time with weapons off and no damage taken.
- Hullmods: Fits count 60 more built-in hullmods, with the hullmods they block.
- Hullmods: Fits count PD Assault Conversion and UAF's Enhanced PD.
- Weapons: The Secrets of the Frontier drone launchers count by the drones they keep in flight.
- Fits: Ships with six or fewer weapon mounts compare pairs of small mounts too.

## 0.5.139 - 2026-12-16

- Optimize fleet: Fixed the Cherry Vanguard getting no weapons. Civilian hulls armed and built like warships get a full fit with their modules and keep one cargo, fuel or crew hullmod.
- Civilian ships: The same applies to the Neoyselif Romeo, Neptune, Carpal, Clymene and the THREAT Mule. Warships pick shared gear first.
- Fighters: Special LPCs in cargo or storage are fitted: the UAF ace wings, the Domain Phase Lab, Jaydee Piracy and Underworld special wings, RAT's Supernova and Arma Armatura's battle armor.
- Weapons: Fixed quest, research and salvage weapons counted as cheat-only. This covers Industrial Evolution research weapons, weapons traded by Ross in Domain Phase Lab, the Gungnir Relic Railgun, the Soliton Burst Emitter and more.
- Weapons: Emergent Threats' warp torpedoes count their extra 200 energy damage per hit.
- Ship systems: Fits count Damper Field, Temporal Shell, Entropy Amplifier, EMP Emitter and 21 more systems from mods.
- Hullmods: Makeshift Shield Generator is considered for ships without a shield.
- Hullmods: Fits count Exogrid, Auroran Engineering, Gaderoga, Quantum Damper, Adaptive Temporal Shell, Archon Tuning - Peakfire and Fighter Defense Extender.

## 0.5.138 - 2026-12-16

- Specialists: Added support for officer specialists from Jaydee Proficiencies and Jaydee Piracy, the Dancer included. The mods are optional.
- Specialists: Fits for a ship commanded by a specialist or by the player as an apprentice count Deep Eutectic Grid, Dancing, Perfect Prediction, Applied Contravention and Materiel Subsumption. Other specialist skills count by the ship stats they change.
- Specialists: AI core placement gives the Dancer the automated ship where it adds the most. With Cerebral Symbiance that ship uses no automated ship points and loses no readiness.
- Specialists: "Pick specialist skills" in the Optimize fleet panel spends open skill points on the skill with the highest build score gain. On by default. Skills that take an item are only suggested.
- Fleet analysis: Ships with a specialist in command list the specialist skills their fit counts. The Optimize fleet plan lists them too.

## 0.5.137 - 2026-12-16

- Optimize fleet: Added AI core placement. Cores in cargo, in this market's storage and on automated ships go where they add the most to the fleet's build score for the ships' deployment points.
- AI cores: Cores from other mods are included. Each one counts with its own skills, personality and automated ship points.
- AI cores: The automated ship point limit is read from the game when the plan starts, with changes from other mods such as Easy Sector. The plan goes over the limit only when the cores are worth more than the combat readiness every automated ship loses.
- AI cores: Ships that need no Automated Ships skill use no points and lose no readiness.
- AI cores: Added points and placement rules for cores from Crab Shack, Emergent Threats: IX Revival, Knights of Ludd, Nightcross Armory, Secrets of the Frontier and Ship Mastery System.
- AI cores: Integrated cores, cores on locked or hired ships, Sierra and cores that come with a hullmod stay where they are.
- AI cores: "Place AI cores" in the Optimize fleet panel turns placement on or off for the save. On by default. The panel lists every change, the points before and after, the limit and the cores left over.
- Random Assortment of Things: Officer placement includes automated ships with a crew conversion.
- Optimize fleet: Officers, AI cores and alterations stay where they are when the plan runs again on an unchanged fleet. A change of ships, s-mods, officers, skills, cores or alteration items opens the placement again.
- Optimize fleet: Officers and alterations move only for a larger gain. Officers: 8 percent, was 3. Alterations: 10 percent, was 5.
- Optimize fleet: Upgrade levels and hull quality are bought one at a time across frames, and each ship is refreshed once after its purchases. The panel shows the count.

## 0.5.136 - 2026-12-16

- Build score: Vents and capacitors count the ship's flux multipliers (Safety Overrides, Militarized Subsystems, XIV hulls, Faulty Power Grid, timeflow).
- Build score: Added damage taken by damage type, hit strength against armor, weapon and engine repair time, minimum armor, hull repair in combat and soft flux from shield hits. Solar Shielding, Enhanced Structural Upgrade, Imperial Targeting Package and Automated Repair Unit score higher.
- Build score: Fusion Cores counts by how close the fit's weapon flux comes to the ship's dissipation.
- Missiles: Fixed the Cloudburst and Stormfront launchers, the Tornado and the Inferno counting their warheads twice. Cloudburst was rated about 6 times too high.
- Missiles: The P-Wave launcher counts its reload only on phase ships. Missiles that reload lose a share to enemy point defense, as other missiles do.
- Weapons: Composite weapons from Emergent Threats get no ballistic bonuses. The Stinger Catapult counts about half as much for point defense.
- Weapons: Hazard MRM and Semibreve are left out of fits. Both can damage their own ship.
- Optimize fleet: Fixed ships with the no_autofit tag being skipped, such as the Genesis and Ninmah. Owned ships with ordinary mounts get weapons, hullmods and s-mods. Script ships and parts with nothing to fit stay as they are.
- Optimize fleet: Ships hired through Nexerelin mercenary contracts stay as they are and get no augments or upgrade levels.
- Optimize fleet: Fixed later passes leaving small mounts empty that the first pass had filled, seen on Onslaughts.
- Hullmods: Fixed Armor Energizer Matrix being fitted with drawbacks off. Its dissipation penalty shows only in combat.
- Hullmods: The s-mod forms of Cosmic Shunt and Superconducting Conduits count their larger effects. Phase coil hullmods from other mods count like Adaptive Phase Coils.
- Roles: Carriers that the game flies as line ships are battle carriers. 12 mod hulls have corrected roles.
- Roles: The Iapetus (TW), Persean Express, Jaydee Atlas, Knarr, Collier and Carrack get combat fits.
- Ship systems: Added Spinout (Longquest), Spatial Disturbance (Genesis), Incubus Drive, Drone Overdrive, Missile Augmenter, Fuller Auto (Valken-X) and Citadel.
- Log: A ship that keeps its plan from an earlier pass gets a line with both scores.

## 0.5.135 - 2026-12-16

- Random Assortment of Things: Optimize fleet places hull alterations. Each one in cargo, in this market's storage or on a ship goes to the ship where it adds the most to the build score for the ship's deployment points. One per ship.
- Random Assortment of Things: Alterations that raise burn go to the civilian ships that slow the fleet, when there are enough for all of the slowest. The ones that save supplies and fuel go to the free ships that cost the most to run.
- Random Assortment of Things: "Place alterations" in the Optimize fleet panel turns placement on or off for the save. On by default. The panel lists every change before Apply.
- Random Assortment of Things: AI Conversion, the crew conversions, Primordial Stream and Delta Assistant stay where they are.
- Random Assortment of Things: Temporal Gear, Phase Stabiliser, Boost Redirector, Soft Shields, Plasmatic Shield and Magnetic Storm count in build scores.
- Rumours of Neoteric Designs: Fixed Optimize fleet skipping the Stella Tempestas. It gets weapons, hullmods and s-mods.
- Khe's Tech: Fixed Optimize fleet skipping the Phase-Warped Tesseract and the Phase-Warped Facet. They get weapons, hullmods and s-mods.

## 0.5.134 - 2026-12-15

- Refit screen: Fixed Fleet analysis and Lock this ship sitting in separate corners or missing. The four buttons fill two columns right of Autofit. Reported by Miiira.
- Refit screen: Buttons with no free cell in those columns go together in one block above the button grid.
- Log: The placement line names what takes each cell that was tried.

## 0.5.133 - 2026-12-13

- Autofit: The preview of an Optimal fit runs in steps of about 8 ms a frame. The preview shows the current loadout and a progress line until the fit is ready.
- Autofit: A click on another goal, a box or another ship ends the running fit. Confirm finishes the running fit and applies it.
- Optimize fleet: Fixed the s-mod change planner passing over the best change on some ships with many hullmods to choose from. Every new s-mod gets the screen, and the search of a change tries the 8 best by screen.

## 0.5.132 - 2026-12-13

- Optimize fleet: A second plan of the same fleet takes each ship's first-pass plan from the run before. The ship, its captain, augments, the stock, the credits, the options and the settings must be the same, and the plan must score the same.
- Optimize fleet: Kept plans last 30 minutes and are cleared at game load. Ships with modules are planned again each run.
- Optimize fleet: A run that took plans from the run before does not change the planning time estimate.

## 0.5.131 - 2026-12-13

- Optimize fleet: An s-mod screen scores every hullmod in its first round and the best 12 in the later rounds.
- Optimize fleet: Each new s-mod of an s-mod change gets one score first. The best 8 get the screen.
- Optimize fleet: The search of an s-mod change tries the new s-mods its screen kept.
- Game load: Fixed a pause on the first Optimize fleet or Autofit click after a load. The obtainable weapons and wings are read while the save loads.
- Extra System Reloaded: A failure after an upgrade payment is logged with the amount paid, and the amount counts as spent.
- Log: Added a warning when a ship's loadout can't be copied before an Optimal fit.

## 0.5.130 - 2026-12-13

- Optimize fleet: Apply to all ships changes a few ships each frame, within about 8 ms a frame. The panel shows the step and the ship count.
- Optimize fleet: Apply to all ships, Settings and Fleet analysis do nothing while the apply runs. Close finishes the apply first.
- Optimize fleet: The change list and the d-mod repair scores after the plan are worked out a few ships each frame.
- Optimize fleet: Plan fleet reads the ships in storage and updates the shops a few each frame before the plan starts.
- Optimize fleet: The planning time line is kept over the Less and More clicks.
- Refit screen: Method lookups are cached by class.

## 0.5.129 - 2026-12-13

- Optimize fleet: Rules from jao_rules.csv are indexed by kind. A fit reads one kind's rows where it read the whole file.
- Optimize fleet: The never_use check runs once for each weapon in a fit.
- Optimize fleet: A hullmod that needs an item is left off when the item check fails.
- Log: Added warnings for a failed read of the ships in storage, a failed Extra System Reloaded sync, and a failed read of the story points spent on removed s-mods.
- Log: Added a warning when a ship's own weapons and LPCs can't be taken out of the plan's stock.

## 0.5.128 - 2026-12-13

- Optimize fleet: S-mod changes take fewer searches. Every change of a ship is screened first, and the changes are searched best screen first.
- Optimize fleet: A change whose screen is out of reach of the needed gain gets no search. Its second and third new s-mods are searched when the first comes within a quarter of the needed gain.
- Optimize fleet: Later changes of a ship screen the 8 best new s-mods of its first change.
- Optimize fleet: Fixed a pause on the first Optimize fleet of a game session. The merged mod settings are read while the game starts.
- Extra System Reloaded: The "none this time" line names one reason: every allowed level is bought, the credit limit can't pay the next level, or no level left is worth its price.
- Log: A ship's module fits are written as one line for each different fit, with a count.
- Log: A repeated list of hullmods skipped for drawbacks names the ship that had it first.

## 0.5.127 - 2026-12-11

- Crab Shack: Optimize fleet plans the Longquest and the Houndslaught. Their modules get weapons, vents and capacitors from Optimize fleet and from the Autofit button.
- Rules: Added the fit_anyway rule kind to jao_rules.csv. It lists hulls that are fitted when the hull or the variant carries the no_autofit tag.

## 0.5.126 - 2026-12-11

- Extra System Reloaded: Added "Max out the rest" to the Optimize fleet panel, on by default. Once no level is worth its price, the credits left in the credit limit buy every other level, cheapest first.
- Extra System Reloaded: Max-out order: warship combat levels and hull quality, then Logistics, Cargo Holds and Sensors on every ship and Conditioning on warships, then combat levels on civilian ships. No overclock levels.
- Augments: Added "Fabricate augments" to the Optimize fleet panel, off by default. At a market where Extra System Reloaded makes augments (Orbital Works), free augment slots get new augments at its credit price.
- Augments: An augment is made when it adds the minimum gain per 10,000 credits to the ship's build score. Fabrication is paid from the credit limit before shop items.

## 0.5.125 - 2026-12-11

- Extra System Reloaded: Logistics and Conditioning levels are now bought for cruisers and capitals. On a warship they count for their supply, fuel, crew and readiness savings on top of the build score.
- Extra System Reloaded: Added upgrade weights per hull size. Defaults: cruisers logistics=1, conditioning=1. Capitals logistics=1.5, conditioning=1.5. Frigates and destroyers: none.
- Extra System Reloaded: Civilian ships get Logistics, Cargo Holds and Sensors. Each level goes to the listed upgrade with the lowest level on the ship.
- Settings: "Upgrades for civilian ships" is a new setting with the new default. A list saved under the old setting is not carried over.

## 0.5.124 - 2026-12-10

- Refit screen: Fixed the Optimize fleet button missing on ships whose weapon slot markers reach the button grid.
- Log: The button placement line names what holds a spot that was not free.

## 0.5.123 - 2026-12-10

- Optimize fleet: Faster planning for ships whose s-mod slots are full. An s-mod change for credits is screened with the ship's current weapons first, and gets a full search when the screen shows at least half of the gain a change needs.
- Log: A ship's fit line lists its s-mod work: time, searches and screens.

## 0.5.122 - 2026-12-09

- Starship Legends: Optimize fleet answers a ship's open trait suggestion. It takes the offered trait when that trait is worth more to the ship, and otherwise disregards the suggestion.
- Starship Legends: A trait's worth on a warship is what it adds to the ship's build score. Logistics, crew and loyalty traits use a value table with a warship column and a civilian column.
- Optimize fleet panel: Added "Answer trait suggestions". On by default. Locked ships keep their suggestions.
- Settings: Added "Trait weights", e.g. damage=1.5, cargo_capacity=0.

## 0.5.121 - 2026-12-09

- Mod id: auto_outfitting. Saves and LunaLib settings carry over.

## 0.5.120 - 2026-12-09

- LunaLib: Settings saved in 0.5.118 and 0.5.119 are kept.

## 0.5.119 - 2026-12-09

- Release: Removed an unused jar from the zip.

## 0.5.118 - 2026-12-09

- Files: The jar is `jars/autooutfitting.jar`.

## 0.5.117 - 2026-12-09

- Compatibility: Set the game version to 0.98.5a-RC10. Starsector 0.98a and 0.98.5a up to RC10 are supported.
- D-mod repairs: Fixed a repair paid with parts not being counted on Starsector 0.98a.

## 0.5.116 - 2026-12-09

- Optimize fleet: Fixed the credit limit line leaving upgrade levels out of what the plan spends.
- Extra System Reloaded: Added hull quality. "Improve hull quality" in the panel, on by default. A quality step is bought when it adds more to the build score per credit than the ship's next level. Works at a market with Heavy Industry or Orbital Works.
- Extra System Reloaded: Added the setting Highest hull quality to buy (percent, 0 = ESR's cap).
- Extra System Reloaded: Added upgrade weights: one list for all warships and one per role (Skirmisher, Flanker, Line, Anchor, Carrier, Battle carrier, Support, Phase, Missile boat, Brawler). A weight multiplies an upgrade's gain on that hull. 0 means never buy it.
- Extra System Reloaded: Default weights: engines 1.25 on Skirmisher and Flanker, hangars 1.5 on Carrier and 1.25 on Battle carrier, defenses and systems 1.25 on Phase, magazines 1.25 on Missile boat, durability 1.25 on Anchor and Brawler.
- Extra System Reloaded: A fleet upgrade (logistics, holds, sensors, conditioning) is scored on a warship when a weight list names it. Conditioning is named for Skirmisher by default.
- Extra System Reloaded: "quality" works as an id in the warship and civilian upgrade lists.
- Extra System Reloaded: The planned list shows each ship's role and its hull quality change.
- Compatibility: Added support for Starsector 0.98.5a-RC10, where CoreUIAPI is a UI panel.

## 0.5.115 - 2026-12-09

- Extra System Reloaded: Fixed ships kept on their loadout (the refit screen's ship on a stock loadout, no_autofit hulls) getting no upgrade levels. Locked and mothballed ships get none.
- Extra System Reloaded: Fixed the materials option skipping a level when the goods ran short. The box is now "Pay with materials first": a level is paid in goods at ESR's materials price (worth 60% of the credit price, no credits) while cargo and storage hold them, then in credits.
- Extra System Reloaded: Paying in materials leaves 30 days of supplies in fleet cargo.
- Extra System Reloaded: Added the setting Upgrades for civilian ships, in order (default logistics, holds). Civilian ships get only that list.
- Extra System Reloaded: Changed Minimum gain per upgrade level to percent, default 0.1 per 10,000 credits (was 0.5). The old setting key is not read.
- Extra System Reloaded: Best gain per credit weighs each ship's gain by its deployment points.
- Extra System Reloaded: Upgrade ids are read from ESR.
- Extra System Reloaded: The build score applies every level a ship has, existing and planned.
- Extra System Reloaded: Improved planning speed. Levels the credits cannot pay are skipped. After a level is bought only that upgrade is scored again, with a full rescore every third level.
- Settings: Renamed "Upgrades to buy, in order" to "Upgrades for warships, in order".
- Patch notes: Corrected 0.5.114. Levels are planned after the fits are made, and the materials price takes no credits.

## 0.5.114 - 2026-12-09

- Extra System Reloaded: Optimize fleet buys upgrade levels. "Buy upgrade levels" in the panel, off by default, works at a friendly market with a spaceport. What the credit limit has left after shop items, s-mod changes and d-mod repairs goes to levels at ESR's prices for that market.
- Extra System Reloaded: Ship order setting: Flagship then biggest (default), Biggest first, Smallest first, Flagship only, or Best gain per credit across the fleet. One box per ship type in the panel; civilian ships off by default.
- Extra System Reloaded: On each ship the level that adds the most to its build score per credit goes first, and it has to add Minimum gain per upgrade level (0.5% per 10,000 credits by default).
- Extra System Reloaded: Settings: Highest level to buy (0 = ESR's maximum), one cap per hull size, Most levels per ship per Optimize fleet, Upgrades to buy in order (a fixed list, the only way to get the fleet upgrades), Never buy these upgrades.
- Extra System Reloaded: "Pay with materials too" uses ESR's materials price (commodities from cargo and storage, no credits). "Overclock with story points" buys levels past ESR's maximum for a story point each, above the reserve. Both off by default.
- Extra System Reloaded: The panel lists every ship's planned levels before Apply. At Apply each level is checked again against the ship's level, the bill and the story points.

## 0.5.113 - 2026-12-07

- Autofit: A weapon or LPC the game refuses on Confirm is no longer charged.
- Autofit: Gear bought for a ship's modules stays charged when the Optimal fit fails and the game's autofit takes over.

## 0.5.112 - 2026-12-07

- Order fleet weapons: Counts the same gear Optimize fleet uses. Civilian ships' module gear, and all gear on locked civilian ships, is no longer counted as free for warships.

## 0.5.111 - 2026-12-07

- Autofit: Fixed weapons and LPCs bought from a market going uncharged when the Optimal fit failed and the game's autofit took over.
- Autofit: Bought LPCs are recorded under the game's own key, so a bay the game clears again drops its charge.

## 0.5.110 - 2026-12-07

- Order fleet weapons (AoTD): Only ships sent to custom production use Tenebrium Cells. Fixed a ship over the budget, or one at the RAT settlement, holding the cells a covered ship needed.
- Order fleet weapons (AoTD): Earlier orders moved into AoTD's production count the cells they use.

## 0.5.109 - 2026-12-07

- Autofit: Fixed the last weapons being refused on Confirm when the plan builds in a hullmod the ship already had.
- Autofit: Fixed weapons being refused on Confirm when a new hullmod lowers weapon OP.
- Wings: Fighter guns with linked barrels, several beam rays or MIRV warheads count each hit, as ship weapons do. Their armor damage was counted too high.

## 0.5.108 - 2026-12-07

- Optimize fleet: Fixed a locked or unplanned civilian ship's module weapons being taken out of the stock other ships plan from.
- Reverse engineering: A kept civilian ship's module weapons no longer hold back spare copies from the Reverse Engineering Storage.

## 0.5.107 - 2026-12-07

- Range: The Point Defense skill's flat range goes only to weapons with the PD hint, as in the game.
- Range: A non-beam PD range multiplier scales the weapon's range before flat bonuses, as in the game.
- Emergent Threats: Carriers with AI Subsystem Integration fitted as an ordinary hullmod can fly crewed wings. Its drones-only rule applies only when it is built in or an s-mod.
- Emergent Threats: Adaptive Drone Bay allows crewed wings under Drone Tactics, with AI Subsystem Integration as an s-mod or the Abomination Interface.

## 0.5.106 - 2026-12-07

- Autofit: Fixed a new skill (or an elite upgrade) on the captain or the player not counting when the same ship was fitted again within 5 minutes.

## 0.5.105 - 2026-12-07

- Optimize fleet: Civilian ships with modules keep their module weapons and wings. Fixed those items also being planned onto warships, which left empty mounts.
- Performance: Fits reuse the hullmod set's key while pricing weapon OP.

## 0.5.104 - 2026-12-07

- Imperium 2.7.0: Fundae SRM Pod extra fragmentation damage is 240 a hit.
- Ship and Weapon Pack 1.17.0: Heavy Ion Blaster arcs deal 62.5 damage each.
- IX Revival 1.5.1: Conversion Lance explosion is 1400.
- Stardust Ventures 0.9.7: Added the Solar Flare's Solar Wind system (fighter damage +20%).

## 0.5.103 - 2026-11-27

- S-mods: S-mod planning is faster. Each s-mod set's fit is searched once per ship and reused by every pass, including "Wait for the best hullmods".
- S-mods: The second and third picks only try hullmods that improved the ship as the first pick, at most 40.

## 0.5.102 - 2026-11-27

- S-mods: Hullmods with a drawback are never built in, with "Allow hullmods with drawbacks" on or off. This covers stat drawbacks, combat-only drawbacks, s-mod penalties and Shrouded hullmods.
- S-mods: A hullmod whose penalty goes away as an s-mod can be built in (Omni Shield Emitter).
- S-mods: Building in a hullmod the ship already has frees its OP for weapons and other hullmods.
- S-mods: A ship's modules build in no engine or logistics hullmods.
- Civilian ships: Fleet-wide s-mods skip hullmods with a drawback.
- Settings: "Allow hullmods with drawbacks" stays off by default.
- Drawbacks: The drawback check also reads overload time, max CR, shield damage by type, malfunction chances, shield turn and unfold rate and zero-flux boost.
- Drawbacks: Added combat drawback rules for A_S-F Electromagnetic Flux Stabiliser, Khe's Tech Rolling Nines and The Otto System, and Emergent Threats Field Repair Nanites and Adaptive Entropy Arrester.
- Damage model: Kinetic missiles count the target's shield efficiency.
- Damage model: Damage hullmods have no turn-rate limit.
- Damage model: Regenerating missiles get the missile ammo bonus.
- Range: Ballistic Rangefinder follows the game's mount type rule. Hybrid mounts get twice the bonus, at least 100.
- Range: Beam PD range penalties count (A_S-F Overclocked Targeting Unit).
- Ship systems: Added 70 rows for weapon, time, flux and defense systems from A_S-F, Diable Avionics, Emergent Threats, RAT, Seeker, Threat Tech, Yunru, Arma Armatura and Tahlan, and the vanilla Fortress Shield.
- Ship systems: A_S-F AURA, Adaptive Burst and EMP Emission count the damage of their system weapons.
- Ship systems: Nightcross Flickerfield uses the 2.2.2 numbers. Project Arondight Spotter Lattice counts beam damage once.
- Ship roles: Teleporters and displacers without a copy render (Diable Flicker cores, Valkyrian and JaydeePiracy teleporters) count as jump systems.
- Ship roles: Plasma Burn and Temporal Shell copies count like the vanilla systems. Movement systems named without a keyword count by their AI hints.
- A_S-F: Removed the Wasteland row (a MIRV in 1.8.0). Klabu blast is 300. Added Expiation.
- Weapons: Added IX Plasma Lancet and Plasma Lancet Repeater (damage past the armor) and RAT Cecaelia Shotgun (8 pellets).
- Arma Armatura: Basilisk and PERCEPT Orb count x0.75 for blasts that hit allies.
- Wings: New rule kind wing_value. CFT Arkyd, Diable Warlust and Hoar, ED Maltese and HPST UF03 and Scarp count their drone, repair, time and flak systems.
- Knights of Ludd: Heavy Armor, Reinforced Bulkheads and Blast Doors count the protection Knight Refit gives the modules.
- Modules: Modules tagged no_autofit keep their fit (armaa Spriggan Weapons Pack, Nightcross Moonbeam and Lo Sulci modules).
- Optimize fleet: Apply works for plans that only repair d-mods or send items to reverse engineering.
- Optimize fleet: Changes to a module's wings and hullmods count as changes.
- Optimize fleet: A plan fails when hullmod scripts take more OP than its vents and capacitors. The ship keeps its old plan or its own fit.
- Optimize fleet: Module s-mods that fall back to ordinary hullmods come off when the module is over its OP. Freed OP goes to vents and capacitors.
- Optimize fleet: Civilian plans don't count toward the fleet mix.
- Optimize fleet: Off-screen fits refresh ship stats after a hullmod check reads them. Ships with Makeshift Shield Generator can take shield hullmods.
- Feedback weapons: One per ship also when a kept mount comes later in slot order.
- Logistics: The survey target is recounted on each game load.
- Order panel, Fleet analysis: Long lists scroll.

## 0.5.101 - 2026-11-27

- Ship roles: Teleporter and displacer systems from mods count like the vanilla Phase Teleporter and Displacer (A_S-F Light Phase Teleporter, IX and Vice teleporters, mod skimmers).
- Point defense: PD range penalties in percent are counted (Advanced Targeting Core, Targeting Supercomputer, A_S-F Targeting Adjunct).
- Fragment Swarm: Fixed the swarm never being fitted together with fragment weapons.
- Hullmods: Hullmods that throw an error in their stat effect are skipped. The fit no longer fails on them.
- Hullmods: A hullmod that another fitted hullmod needs is no longer taken off or traded away.
- Autofit: Fixed modules being fitted as whole ships, with their bought weapons unpaid, when an Optimal fit failed with "Optimal fit for every goal" ticked.
- S-mods: Module s-mods are judged on the module as fitted.
- S-mods: The preview counts module s-mods from the story points left after the ship's own.
- S-mods: Waiting for the best hullmods only waits for hullmods the hull can take.
- Optimize fleet: D-mod repairs take Domain-grade Parts from storage only with "Use storage here" on and storage access.
- Optimize fleet: Fixed a d-mod repair on a ship with a stock variant changing that variant for every ship of the design.
- Optimize fleet: Hullmod items are taken and returned for a ship even when a later step fails on it. A failed in-space refit charge no longer puts the ship back on its old loadout.
- Optimize fleet: Plan checks use the ship's own id. Starship Legends and IndEvo get no new save entries per plan.
- Optimize fleet: Extra Systems augments without AO data stay on their ships. Modules no longer count their ship's augments.
- Civilian ships: Built-in weapons on logistics fits get weapon groups.
- Search: Fixed weapons and wings being added to a ship already over its OP limit.
- Search: Weapon pruning on busy slots counts slot-based range and reload effects.
- Wings: A fighter weapon with no finite fire rate no longer breaks its wing's score.
- Rules: Combat rows can name hulls (HULL=, NOTHULL=) or apply only as an s-mod (SMOD=, NOSMOD=).
- Khe's Tech: Buttercup Time Reactor counts its s-mod effect (time and damage taken x1/3).
- Emergent Threats: Dweller Boost time flow skips the Shrouded Eye.
- Debug refund: Story points are refunded for every ship whose s-mods came off, also when a ship's refresh fails.
- Performance: Weapon OP is priced from one stat refresh per hullmod set (was one per weapon).
- Log: Module lines with nothing chosen are not written. Weapon group lines need the debug log.

## 0.5.100 - 2026-11-27

- Advanced Modifications: Fixed Overcharge being added to ships with no ship system (combat crash).
- Advanced Modifications: Fixed Flux Shield Matrix being added to ships with no shield (combat crash with Delta Subsystem).
- Advanced Modifications: Updated 14 hullmods to 1.4. Vista Circuits time flow 6.5%, Infinity Targeting Core double damage 6%, Flux Core Overdrive damage taken while venting, Nano Hull with Delta Subsystem.
- Advanced Modifications: Combat Analyzer, Delta Shield Generator, Infinity Targeting Core and Prismatic Shield count their s-mod effect as a penalty.
- Vanilla: Gazer and Gazer Pod count 1000 damage a missile (was 200). The hit against armor is unchanged.
- Vanilla: Recovery Shuttles follows the RC9 rules (pilots recovered, logistics hullmod).
- Emergent Threats: IX EWAR suites count one arc every 5 s (were 5 times high). Abyssal Scythe counts one burst per 2 s.
- Emergent Threats: Slots the mod fills on the Shrouded Maw, Shrouded Tendril and Iris (IX) are left alone.
- Emergent Threats: Dweller Boost time flow and the Dweller Entropy Projector are counted.
- A_S-F: Added Spread Flare Launcher and Flux Siphon. Istina counts as a Flanker and Actuary as Support.
- Secrets of the Frontier: Amaranth Resonance Cage counts its bolts.
- Tahlan: Vent Weapon Boost, Reality Glitch, Volatile Vents and Volatile Dissipation are counted.
- Blinding-class Super Battlecarrier: Omega Blinding counts as a Battle carrier.
- Hullmods: Added 71 rows for hidden built-in and new hullmods from mod updates.

## 0.5.99 - 2026-11-26

- Weapons: Damage a script deals straight to hull counts past the armor and while the armor is still up. Domain Phase Lab's Black Hole Projector and Song of Time use it.
- Weapons: A weapon whose script hits armor harder than its listed hit counts that hit strength. Unthemed Weapons' Void Ray (600) and Morph Cannon (1450) use it.
- Ship systems: Systems that deal damage count as a weapon on their ships. ED Shipyards' Grand Salvo (Beagle, Dobermann) and Nightcross Armory's Broken Wings (Nanz, Voyager) use it.

## 0.5.98 - 2026-11-26

- JaydeePiracy: The Arcubus counts the Magnetic Accelerator's +100% range on its large ballistic hardpoints.
- JaydeePiracy: The Lupara's guided missiles count as unguided. Dumb-fire Conversion takes away their turning.
- JaydeePiracy: The Advanced, Ancient and Combatmaster lidars boost medium and large guns in any mount. Small guns and beams count as off while they run.
- JaydeePiracy, Gladiator Society: Pursuit Drive, Unstable Burn, Combatmaster Lidar and the Gladiator burn drive add their average speed to the ship.
- Rumours of Neoteric Designs: Strider and Glider count Ballistic Adapters (ballistic range up to 500 stays, 500 to 600 becomes 500, over 600 loses 200).
- Domain Phase Lab: Energy Rangefinder adds its range to small and medium energy weapons (by the largest energy mount, capped at 700, 750 or 800).

## 0.5.97 - 2026-11-26

- Optimize fleet: Ships whose hull or loadout has the game's no_autofit tag stay as they are and keep their gear (Project Arondight, ED Shipyards and Khe's Tech hulls, the Omega hulls). The Autofit button still works on them.
- Phase ships: Arondight's Durendal, Hauteclere and Joyeuse and Crab Shack ships with right-click systems are no longer read as phase ships.
- Phase ships: A hull counts as phase or not as it was when the game loaded. Rumours of Neoteric Designs' mode hullmods change a hull's defense during play.
- D-mod repairs: Crab Shack super d-mods are never repaired.
- Nightcross Armory: Ships with Stardust Nebula or the Stargazer hullmod get their Stardust swarm counted (15/30/45/60 motes by hull size). The six Stardust weapons are valued on them.
- Domain Phase Lab: Phase Rupture is rated at its 20 OP price under the drone factories (was 999).
- Domain Phase Lab: Euphonium, Flute and Invictus (DPL) get only PD weapons in large mounts. 0.5.96 left those mounts as they were.

## 0.5.96 - 2026-11-26

- Domain Phase Lab: Added scripted effects for 30 weapons, 23 hullmod rows, 7 ship system rows and 7 rules.
- Domain Phase Lab: The large slots on Euphonium, Flute and Invictus (DPL) are not filled or cleared. Defensive Design cuts all damage to 10% while a large non-PD weapon is fitted.
- Domain Phase Lab: Song of Chaos is never picked. It damages its own ship.
- Nightcross Armory: Added scripted effects for 50 weapons, 11 hullmod rows, 14 ship system rows and 45 rules (hullmods its hulls delete, hull-bound weapons and wings, roles).
- Crab Shack: Added 3 weapon rows, 38 hullmod rows, 4 ship system rows, 1 hullmod damage row and 47 rules.
- Crab Shack: Hullmods that rewrite the hull, take a special item or cannot be removed are never added or removed.
- Crab Shack: Gnasher and both Fenrirs get fixed roles. Their right-click systems read as phase cloaks.
- ED Shipyards, Luddic Enhancement, Luddic Enhancement IED: Added scripted effects for 8 weapons, 27 hullmod rows, 8 ship system rows, 2 hullmod damage rows (Grand Salvo) and 20 rules.
- ED Shipyards: The Retriever's fleet repair bonus hullmod is never added or removed.
- JaydeePiracy, JaydeeProficiencies, Gladiator Society, Knights Hospitallar, Heggie Tales: Added scripted effects for 6 weapons, 34 hullmod rows, 14 ship system rows and 8 rules.
- JaydeePiracy: The Hookshot is never picked. It tethers its own ship.
- JaydeePiracy: Relay drone chips that the refit applicator skill deletes are cleared from cargo and storage.
- Rumours of Neoteric Designs, Khe's Tech: Added scripted effects for 3 weapons, 42 hullmod rows, 18 ship system rows and 55 rules.
- Khe's Tech: Hullmods that change weapon OP costs, add OP per weapon, drain hull or delete d-mods are never added or removed.
- Project Arondight, Unthemed Weapons Collection: Added scripted effects for 15 weapons, 12 hullmod rows, 5 ship system rows and 20 rules.
- Project Arondight: Its hullmods are never added or removed. The weapon slots its form code fills are not filled or cleared.

## 0.5.95 - 2026-11-25

- Autofit: Confirm uses the fit the preview made when nothing changed in between. The ship is fitted once.
- Log: A station's or ship's modules with spare OP are written in one line after the last module.
- Log: Hullmods skipped for drawbacks are written once per station or ship, its modules included.

## 0.5.94 - 2026-11-25

- Shrouded hullmods: With Use Shrouded hullmods off, Optimize fleet and Optimal fits take Shrouded Mantle, Lens and Thunderhead off ships and their modules. They were left on before.
- Shrouded hullmods: With Use Shrouded hullmods off, Optimize fleet takes Shrouded s-mods off ships and modules with Change s-mods with credits, before any other s-mod change. Each costs the game's change price for that ship's or module's hull size.
- Optimize fleet: A ship that keeps Shrouded s-mods (Change s-mods not open, or not enough credits) gets a note in the plan.
- Settings: The Use Shrouded hullmods description says what happens when it's off.

## 0.5.93 - 2026-11-25

- Auto Colonies: Added a station fit that runs in turns with the game (startFit, stepFit, fitError, cancelFit on the autofit plugin). Auto Colonies can run its station fits in slices of a few milliseconds per frame.

## 0.5.92 - 2026-11-25

- Compatibility: Starsector 0.98.5a-RC9. gameVersion is 0.98.5a-RC9.
- Optimize fleet: Change s-mods is used only while the colony's heavy industry is working, as in RC9 (not while it's built or disrupted).
- Roles: The Gemini counts as a carrier. RC9 gives it the carrier hint and the AI flies it as a dedicated carrier.
- Diable Avionics 2.9.6: The new Cataphract hulls, Mini SRAB and the weapon changes need no new rules.
- Carter's Freetraders 3.3.3: The Drebbel, the Howell pod and the missile changes need no new rules.

## 0.5.91 - 2026-11-25

- Search: The extra starts that set the most-used weapon aside now fill from both ends in the first two rounds, and get three times the search work of the first two starts (was the same). A Fabricator Unit with Kinetic Fragments in stock no longer scores below its fit without them. On the fleet benchmark 3 of 19 ships score higher (up to +4.8%) and none lower. Fits take up to about twice as long on hulls where the extra rounds run.
- Shrouded hullmods: Shrouded Thunderhead's and Shrouded Lens's flux no longer counts toward the penalty for more guns than the flux supports. They fire on their own and skip a shot when flux is full. Shrouded Lens counts half its flux, since it fires only at targets within 400.
- Order fleet weapons (AoTD): VoK's Abyss-Tech weapons (the Shrouded weapons the Tenebrium Based Weapons project unlocks) are planned only as many times as the free Tenebrium Cells in your colonies' storage cover. Bigger ships get the cells first. The rest are ordered next time.
- Order fleet weapons (AoTD): The panel shows the Tenebrium Cells the order takes and how many are free.

## 0.5.90 - 2026-11-25

- Stations: Every station section is judged as a capital, whatever its hull size: point defense need, incoming fire, armor and EMP. This covers tier 1 to 4 stations, including AotD Star Citadels and the Stella Castellum.
- Stations: Station modules get hullmods. Their OP is not a limit, so every hullmod that adds score goes on. Engine and logistics hullmods and Safety Overrides are left off. Lost speed and turning are not a drawback on a station.
- Stations: Guns on station carrier sections count in full. Before, they were cut like guns on a ship carrier, which filled those sections with point defense.
- Stations: A station fight counts as twice as long as a ship fight. Limited ammo counts for less.
- Station Augments: Tactical Link (+35% ballistic and energy range), K-Type Shield Shunt (no shields, armor x1.4), Deep Shield Dissipators and Axial Overclocking count in station fits. Auto Colonies passes the installed augments.

## 0.5.89 - 2026-11-24

- Fragment Swarm: Auto Outfitting installs Fragment Swarm together with fragment weapons when the hullmod is known, a Fragment Fabricator is in cargo or storage and fragment weapons are in stock. The fit with the swarm must score 1% higher than the fit without it.
- Fragment Swarm: Secondary Fabricator and Fragment Coordinator can go on in the same fit when their items are there.
- Optimize fleet: Each planned swarm takes one Fragment Fabricator from cargo or storage. Two ships don't plan the same one.

## 0.5.88 - 2026-11-24

- Ship stats: Projectile speed, recoil per shot, missile reload rate, overload duration, weapon and engine durability and autofire aim now count, each with a small weight. Extra System Reloaded's upgrades change these.
- Extra System Reloaded: Overload Damper's shorter overload counts through the ship's stats. Its own bonus is halved so it isn't counted twice.

## 0.5.87 - 2026-11-23

- Stations: Guns on stations and station modules count by the share of attackers they reach. Each enemy class fights from its own weapon range (660 for frigates to 1250 for capitals) and closes in part of the time. A 500-range gun reaches 48% of attackers, a 700-range gun 74%, a 1000-range gun 94%.
- Stations: On a midline broadside station module the average range of the non-PD guns went from 933 to 1119. Short-range point defense guns stay.

## 0.5.86 - 2026-11-23

- Flux: Ships may carry more guns than their dissipation sustains. The extra score penalty starts at 2x the flux budget (was 1.4x) and the cut at 3x (was 1.75x). Uptime and burst windows still limit what the guns deal.
- Flux: On the offline benchmark the average weapon flux went from 1.21x to 1.39x dissipation.
- Search: Weapons worth least per OP can be traded for a hullmod that doesn't fit, or for vents and capacitors, several at once.

## 0.5.85 - 2026-11-23

- S-mods: Ship modules get s-mods. They are planned after their ship's own s-mods, from the same story points, and follow their ship's type box and s-mod cap. Station modules get none.
- S-mods: An s-mod on a module must add its share of the ship: the minimum gain is multiplied by the ship's number of modules.
- Optimize fleet: Module s-mods are listed with the ship's s-mods and built on Apply, one story point each.

## 0.5.84 - 2026-11-23

- Vents and capacitors: The OP left after weapons and hullmods is split between vents and capacitors by the ship's score. Capacitors no longer fill to their maximum first on ships that need dissipation more.
- Hullmods: The search compares hullmods against that split. On a ship with low dissipation (Hillock's Guillotine) Hardened Shields went from +0.6% to +5.2% against spending its OP on flux.

## 0.5.83 - 2026-11-23

- Weapon ratings: Guns with both PD hints that fire more than 4 seconds apart count less. Their share of damage against ships falls from 0.6 to 0.25 at an 8 second cycle, and their point defense scales with fire rate.
- Navarchy of Tania: The Nidhogg (one volley every 8 seconds) is rated as a point defense gun. On a line cruiser with two Heavy Autocannons it now scores under the Mark IX, Gauss Cannon and Storm Needler, and well under the Hellbore, Hephaestus and Devastator. The Devastator (3.1 second cycle) is unchanged.

## 0.5.82 - 2026-11-23

- D-mods: Fixed Remove d-mods doing nothing with no ship ticked. A ticked ship that had all its d-mods removed kept its tick, so only that ship counted as picked.
- D-mods: Ticks of ships with no d-mods left, or no longer in the fleet, are dropped when the panel opens. With no ship ticked, every ship of the ticked types is repaired.

## 0.5.81 - 2026-11-23

- Reverse Engineered Private Arsenal: Added "Send new items to reverse engineering" to Optimize fleet, on by default. At a colony with a Reverse Engineering Hub, one of every weapon the hub has not done goes into the Reverse Engineering Storage. Fighter wings go in from Hub II.
- Reverse Engineered Private Arsenal: Spares in cargo and storage go first. A ship's only copy comes off that ship. Locked ships keep theirs.
- Reverse Engineered Private Arsenal: Items in the Reverse Engineering Storage that the hub has already done go back to storage.
- Reverse Engineered Private Arsenal: A free Private Arsenal (Omega core) is used by Optimize fleet without Buy from legal shops.

## 0.5.80 - 2026-11-23

- AI Tweaks: Custom AI goes on capitals only. Ships with Custom AI default to Search and Destroy.
- AI Tweaks: Custom AI comes off cruisers when they are refitted while the Custom AI setting is on.

## 0.5.79 - 2026-11-23

- Stations: Fixed station modules having no weapons in battle after a station fit for Auto Colonies.
- Modules: Ship and station modules are fitted on their own copy. The game's shared stock module variants are not changed.
- Modules: A shared stock module variant that another mod marked as a refit is set back to stock before any fit, and a line goes to starsector.log.

## 0.5.78 - 2026-11-20

- D-mods: Fixed the ship shown on the refit screen never getting repaired. It is repaired on the screen's own copy, which the screen saves.
- D-mods: Ticking a ship for repairs turns repairs on without the Remove d-mods box.
- D-mods: The planned repairs, the parts and credits there were, and the ships picked go to starsector.log.

## 0.5.77 - 2026-11-20

- D-mods: The D-mods section lists every ship in the fleet with d-mods, each with a box. With any ship ticked, only the ticked ships get repaired and the ship type boxes don't apply. The picks are saved per save.

## 0.5.76 - 2026-11-20

- D-mods: Domain-grade Parts remove d-mods one at a time. The d-mod that hurts its ship's score the most, times the ship's deployment points, goes first; the flagship counts double.
- D-mods: A restoration for credits clears a whole ship and is picked only when it is the better deal, on a ship that took no parts.
- Optimize fleet: The plan lists each ship's repair: the d-mods its parts remove, or its restoration price.

## 0.5.75 - 2026-11-20

- Optimize fleet: Added "Remove d-mods" with a box per ship type (frigates, destroyers, cruisers, capitals, civilian), per save and off by default.
- D-mods: Repairs come after the weapons, hullmods, s-mods and s-mod changes, from what's left of the credit limit and the Domain-grade Parts in fleet cargo and storage at the docked market.
- D-mods: Each ship is repaired with whichever is cheaper: parts (the hull's parts per d-mod, at their base price) or a restoration for credits (needs a spaceport).
- D-mods: Ships with the most d-mods times deployment points per cost go first. The ship shown on the refit screen is left out.

## 0.5.74 - 2026-11-19

- Compatibility: Updated for Starsector 0.98.5a-RC8.

## 0.5.73 - 2026-11-19

- Optimize fleet: Added boxes in the S-mods section for which ship types get s-mods: frigates, destroyers, cruisers, capitals and civilian ships. They are saved per save and also apply to Optimal on the refit screen.
- S-mods: A type that is off gets no new s-mods and no s-mod changes with credits. S-mods already on a ship stay.
- Settings: "Civilian ships: build in fleet-wide hullmods" is the starting value of the Civilian box.

## 0.5.72 - 2026-11-19

- Optimize fleet: The planning estimate splits the planner's own time from its share of each frame. A laggy campaign gives the planner less time, and that no longer raises the estimate for later runs.
- Optimize fleet: Ships with modules count the modules' slots.
- Optimize fleet: One run moves the learned speed at most 3 times either way.
- Optimize fleet: The time left counts down with the clock and drops at most 1.5 times faster. Fixed the estimate falling fast once the first ships were done.
- Optimize fleet: The ships done so far correct the estimate gradually.

## 0.5.71 - 2026-11-18

- Auto Colonies: Added a public no-argument constructor to JAOAutofitPlugin, so other mods can create it with getInstanceOfScript. Without a fleet commander the vent and capacitor limits are the base ones.

## 0.5.70 - 2026-11-18

- Stations: Optimal fits on stations (STATION hint) and their modules give speed and handling no value and no evasion, and score against every target size alike.
- Stations: Station cores and modules are fitted as Anchors (carriers stay carriers).
- Auto Colonies: Station fits through the autofit plugin with "jao_optimal_any_goal" ticked. No story points are spent and no cargo is touched on that path.

## 0.5.69 - 2026-11-18

- Place officers: Every officer gets a ship while ships that can take one are free. An officer whose ships all score no gain keeps their own ship, or takes the free ship where they lose least.
- Place officers: Fixed ships of officers dropped from the plan staying marked as taken.
- Place officers: Officers left without a ship are written to starsector.log with the number of ships that can take one.

## 0.5.68 - 2026-11-18

- Optimize fleet: Fixed the time left growing while it plans. Ships not planned yet are scaled by how the ships already planned compared with their estimate.
- Optimize fleet: Fixed the starting estimate. Planning time grows with slots^1.6 per ship, and s-mod planning is no longer counted as the main cost.
- Optimize fleet: The estimate learns one rate per finished run. 0.5.67 learned ship by ship, so the last and smallest ships set the rate.
- Optimize fleet: Expected passes are no longer rounded up to 3.
- Optimize fleet: The estimate and the measured planning time are written to starsector.log.

## 0.5.67 - 2026-11-18

- Optimize fleet: The settings page estimates how long Plan fleet takes, from the ships, their choosable slots, the kinds of weapons and LPCs it can pick from, s-mod planning and officer placement.
- Optimize fleet: The progress line shows the time left while it plans and places officers.
- Optimize fleet: The estimate learns from every finished plan and is kept in the game's common folder (jao_plan_times.json).
- Optimize fleet: Fixed the progress note saying a big fleet takes a few seconds.

## 0.5.66 - 2026-11-18

- Reverse Engineered Private Arsenal: Optimize fleet buys from the Private Arsenal at the docked colony with Legal shops on. With an Omega core in the hub its items cost nothing.
- Reverse Engineered Private Arsenal: Order fleet weapons counts a free Private Arsenal's stock as owned. The Reverse Engineering Storage is never used.
- Navarchy of Tania: Added scripted effects for 6 weapons (Nidhogg and Garra pellets, Agulha Defense System, Acid Howitzer, Purifier, Porcupine Bomb Launcher).
- Navarchy of Tania: Added 22 hullmod rows, 11 ship system rows and 27 rules (hullmods its hulls delete, Combat Autoforge and Battlecruiser Package missile reloads, set effects, roles).
- Navarchy of Tania: S-mods that Ancient Frame deletes are never built in (Integrated Point Defense AI next to Missile Racks and Cargo Holds, Flux Coil Adjunct next to the Solaris set).
- Navarchy of Tania: Change s-mods with credits keeps every s-mod of a complete Ancient Frame set.
- Navarchy of Tania: The Wader gets a warship fit.
- Voidfaring Hubship Start: Added roles for the core and side modules, the Offense Focus system and the drone launchers.
- Weapons: Added a pellets column to jao_weapon_effects.csv (armor sees each pellet, damage per second is unchanged).
- Scoring: Reference targets count each hull design once. Skins and d-hulls are left out.
- Rules: Added the kinds smod_lost, smod_set and warship.

## 0.5.65 - 2026-11-17

- Optimize fleet: Officer placement values an officer by the share the ship's score rises, times the ship's deployment points. Capitals and cruisers get officers ahead of frigates with a similar gain.
- Optimize fleet: The officers note says officers move to where they help the fleet the most.

## 0.5.64 - 2026-11-17

- AI Tweaks: Optimal and Optimize fleet add Custom AI to every cruiser and capital when AI Tweaks is enabled and the hullmod is known. Frigates and destroyers keep what they have. Never built in as an s-mod.
- Settings: Added "Custom AI on cruisers and capitals (AI Tweaks)", on by default.

## 0.5.63 - 2026-11-17

- Optimize fleet: Fixed the settings page shifting right below the credit limit's Less and More buttons and cutting off text at the right edge.

## 0.5.62 - 2026-11-17

- Text: Second voice pass on the LunaLib setting descriptions, tooltips, the Optimize fleet, Order fleet weapons and Fleet analysis panels and the README. Same settings, numbers and ids.

## 0.5.61 - 2026-11-17

- Text: Settings descriptions (LunaLib and the settings file), tooltips, the Optimize fleet, Order fleet weapons and Fleet analysis panels and the README reworded in the author's voice. Same settings, numbers and ids.
- Settings: Civilian ships description says leftover OP goes into vents and capacitors.
- Settings: Minimum gain to buy says Optimize fleet buys only with its shop ticks on.
- Settings: Order weapons for fleet button says turning it off hides only that button.
- Fleet analysis: The interceptors and bombers note says a carrier with too many bombers doesn't send fighters to escort.

## 0.5.60 - 2026-11-16

- Compatibility: Fixed real Nimbus LPCs (IX Revival) being deleted from cargo and storage on save. Only the Nimbus drone wings are removed.
- Optimize fleet: Station modules get their planned vents and capacitors. Modules no longer end up over their OP.
- Optimize fleet: Hullmods that need an item (Fragment Swarm, Shrouded hullmods, Secondary Fabricator) are planned for as many ships as there are items. A ship whose item is gone at Apply skips that hullmod.
- Optimize fleet: Hullmod items come only from fleet cargo when "Use storage here" is off.
- Optimize fleet: The ship on the refit screen stays as it is while it still has its stock loadout. The plan says so.
- Optimize fleet: A ship that can't be planned keeps all its weapons and LPCs. Other ships no longer plan with them.
- Optimize fleet: Closing the panel any way (Escape, a click outside, leaving the refit tab) stops the planning.
- Optimize fleet: Planning that stops part way shows "Couldn't plan the fleet".
- Optimize fleet: The settings page no longer restocks the market's shops each time it is redrawn.
- Order fleet weapons: Closing the panel stops the planning.
- S-mods: The wait timer for better hullmods ends when s-mods are built.
- S-mod changes: A new s-mod only goes on while the ship is at or under its size cap. Hidden and never_remove s-mods are not removed.
- Optimal fit: A stripped Converted Hangar no longer leaves a wing in a bay the ship doesn't have.
- Optimal fit: S-mods already on the ship are not added again as hullmods. Their OP is no longer left unspent.
- Optimal fit: When the fit fails on a hull with no stock goal, the ship goes back to its old loadout.
- Logistics fit: A civilian ship stays within its OP when its s-mods can't be built.
- Carriers: Wings with range 0 stay with the carrier and don't count toward the escort rule.
- Weapons: Mod weapons with infinite or undefined damage figures count as 0.
- Settings: "Optimal goal" off hands the Autofit panel to the game or to other mods.
- Settings: "Order weapons for fleet button" off hides only that button. Optimize fleet, Fleet analysis and Lock stay.

## 0.5.59 - 2026-11-16

- Fleet roles: Added the Brawler role for slow frigates, destroyers and cruisers (Enforcer, Dominator, Monitor and similar). Speed against other loaded ships of the same size now sets the role: slow ships brawl, very fast cruisers flank.
- Fleet roles: Fast ships get survival for outrunning what they fight (Skirmisher most, Flanker less). Phase Skimmer and Phase Teleporter ships count it more, and burn drives and jets add their speed. Plasma Burn doesn't count.
- Fleet roles: Mora, Drover, Gemini and Colossus Mk.III are battle carriers. Monitor and Centurion are escorts. Atlas Mk.II is line artillery.
- Carriers: AI support carriers (Heron, Condor, Astral) take point defense and missiles over guns.
- Flagship: The ship you fly gets a balanced fit. It fights every ship size, carries its own point defense, has kinetic and armor-cracking damage, and keeps its role. A carrier flagship keeps guns. Setting "Balanced flagship", on by default.
- Optimize fleet: The flagship is planned first and gets first pick of the weapons. Special hulls (Ziggurat, Remnant, Omega and other ships no blueprint builds) are planned before others of their size.
- Search: Added extra search starts, each with the most repeated weapon set aside for a fresh fill. Fits were better on 9 of 89 vanilla hulls and worse on none. Fit time is about 20% longer.
- Hullmods: Armored Weapons and Advanced Optics are no longer blocked by the drawback filter for turret turn rate. ECCM no longer counts as a missile range loss.
- Hullmods: High Scatter Amplifier beams deal hard flux, and its damage bonus counts once. Missile Autoloader reloads small missiles only. Makeshift Shield Generator now gives a shield in the model. Accelerated and Extended Shields count more on small ships.
- Hardpoints: Hardpoint aim depends on the ship's turn rate. Auxiliary Thrusters count more on slow hardpoint ships like the Onslaught.
- Checks: 875 automated checks pass.

## 0.5.58 - 2026-11-16

- Optimize fleet: Fixed the settings page staying on screen under the plan after Plan fleet.
- Optimize fleet: Fixed the old page staying on screen after Less, More or Settings.

## 0.5.57 - 2026-11-16

- Optimize fleet: The button opens a settings panel first. Plan fleet plans with those settings. Settings on the plan goes back. Settings are kept per save.
- Optimize fleet: Added "Use storage here". On by default.
- Optimize fleet: Added "Buy from legal shops" and "Buy from black markets". Shops at the docked market are read as the refit screen reads them: open shops only, the shop's own item rules, the refit screen's price with tariff. Black markets include Underworld's Cabal Exchange and Scrapyard. Off by default.
- Optimize fleet: Added a credit limit for shop items and s-mod changes: 10%, 25%, 50%, 75% or 100% of your credits. 25% by default. Bigger ships buy first. A ship that would go over the limit uses what you own.
- Optimize fleet: Added "Build in s-mods with story points". Until it is set on the panel it follows the Autofit panel's box. The Autofit panel's boxes now change only the single-ship Optimal fit.
- Optimize fleet: Added "Change s-mods with credits". It uses the game's Change s-mods at your own colony with heavy industry: 75,000 to 250,000 credits per s-mod removed or added, no story points. A change is made only on a ship with no free s-mod slot, when the ship gets at least 10% stronger (more on small ships) and the price fits the credit limit. Removed s-mods are not built back in with story points. Off by default.
- Optimize fleet: Place officers, Place augments and Strip stored ships moved to the settings panel.
- S-mods: The minimum gain per s-mod is scaled by ship size: x 20 / deployment points, from 0.5x to 4x. A 5 DP frigate needs 4x, a 40 DP capital 0.5x. Setting "S-mods favor bigger ships", on by default.
- S-mods: Frigates get at most 1 s-mod and destroyers at most 2. S-mods already on the ship count. Settings "Most s-mods on a frigate" and "Most s-mods on a destroyer".

## 0.5.56 - 2026-11-16

- Compatibility: Starsector 0.98.5a-RC7.

## 0.5.55 - 2026-11-16

- Extra System Reloaded: Augment moves are confirmed with ESR before items change hands. An augment ESR still lists stays installed, and no copy goes back to cargo.
- Extra System Reloaded: At Apply, nothing moves to a ship that left the fleet, has no free slot or fails ESR's requirement. Nothing is removed while ESR's "Removing destroys the augment" is on.
- Extra System Reloaded: ESR's hullmod is synced again on every ship whose augments changed, after the refit screen saves.
- Extra System Reloaded: Temporal Capacitor's extra charge and charge regen count only for systems with charges. Fire Control Equalizer adds to Ballistic Rangefinder, from the weapon's own range.
- Hullmods: Conflict checks and the Reactive Combat Shields limit read the planned hullmod set, its s-mods and the hull's built-ins.
- Optimize fleet: Stored ships are stripped only if they are still in storage at Apply. A stored ship that can't be read is left as it is.
- Optimize fleet: Augment lines show only when there are augments. "Augments not placed" lists those left in cargo or storage.

## 0.5.54 - 2026-11-15

- Hullmods: Fixed hullmods being added next to an s-mod or built-in hullmod that conflicts with them. Example: Hardened Shields next to an s-modded Prismatic Shield, whose script deletes it and leaves 25 OP unspent.

## 0.5.53 - 2026-11-15

- Optimize fleet: Added "Strip stored ships". With it ticked, the weapons and LPCs on ships in your storage at this market join the stock, and Apply takes them off. What the fleet doesn't use goes to storage as items. Locked ships keep theirs. Off by default, set per save.
- Optimize fleet: The panel's options (Place officers, Place augments, Strip stored ships) are on their own row above the buttons.

## 0.5.52 - 2026-11-15

- Extra System Reloaded (Oddisz Edition): Optimize fleet places augments. Each augment in cargo, in this market's storage or on a warship goes to the ship where it adds the most. Slots, one of each per ship and ESR's install requirements are followed.
- Extra System Reloaded: Augments move only at a friendly market with a spaceport (ESR's Extra Systems bay). With ESR's "Removing destroys the augment" on, installed augments stay and only free slots are filled.
- Extra System Reloaded: "Place augments" in the Optimize fleet panel turns placement on or off for the save. On by default. The panel lists every ship's augment changes before Apply.
- Extra System Reloaded: Fits count each ship's augments: Nanolattice armor repair, Missile Autoforge reloads, the Fire Control Equalizer's range, Overload Damper on shielded ships, and the stat effects of the rest.
- Phase ships: Phase cloak upkeep changes (Phase Coil Tuner and others) are counted.

## 0.5.51 - 2026-11-15

- Shields: Shield damage taken by damage type is counted against a reference mix of incoming fire. Prismatic Shield (kinetic x0.5, HE and fragmentation x2) scores x0.88 on top of its x0.8. Submatter Shield, Solar Shielding, Stardust Core and SotF Daydream hulls also count by type.
- Emergent Threats: Reactive Combat Shields is added only where it works: shield efficiency worse than 0.6 after other shield changes, or an Interdictor Array installed. It showed a warning and did nothing on 0.6 shields (Thorn, Paragon) and with Prismatic Shield.
- Secrets of the Frontier: The Thorn's Hypnagogic Incursion is counted: ballistic and energy ammo regen and rate of fire x10 during the dash, no damage taken. Missiles get no ammo back from it.
- Rules: Added the rule kind shield_eff_min to jao_rules.csv.

## 0.5.50 - 2026-11-15

- Random Assortment of Things: Hyperspatial Javelin and Hyperspatial Dart shots count as homing. They land on every target size, and turret turn rate does not lower their score.
- Random Assortment of Things: Their reload counts x2 while phased on phase-cloak ships, for an estimated 35% of a fight. Other ships get the normal reload.
- Random Assortment of Things: Charge bonuses no longer raise their score. Their scripts fix the charges at 5 (Javelin) and 6 (Dart).
- Weapon effects: Added the columns homing, phaseRegenMult and fixedAmmo to jao_weapon_effects.csv.

## 0.5.49 - 2026-11-15

- Advanced Modifications: Added support for its 23 hullmods. Effects that only show in combat are counted: Infinity Targeting Core range and double damage, hull and armor repair, shield immunity windows, flux bursts, timeflow and damage taken.
- Advanced Modifications: Alpha Subsystem, Delta Subsystem, Weapon Control Supercomputer and Crystallized Armor use up cores or transplutonics on install with no refund. Autofit adds them only to ships that already paid.
- Advanced Modifications: Crystallized Armor counts as removing the shield. Combat-only drawbacks (Crystallized Armor, Galvanized Armor, Nano Hull, Delta Shield) follow "Allow hullmods with drawbacks".
- Rules: Added the rule kinds combat, no_shield, drawback and paid_install to jao_rules.csv.

## 0.5.48 - 2026-11-14

- Civilian ships: OP left after every logistics and survival hullmod goes into vents and capacitors, alternating, up to the hull's limits. Before, it stayed unspent.

## 0.5.47 - 2026-11-14

- Fleet-size skills: The test ship gets the fleet's data, so Automated Ships, Phase Corps, Flux Regulation, Crew Training and Carrier Group scale with the fleet as in the game. They were read at their full bonus.
- Built-in wings: Count in the ship's score (their point defense and role) and in the fleet's wing balance.
- Point defense need: Canister Flak and flare systems lower it (judgment 0.8 to 0.95).
- Flux Shunt (IX and ET): Its 3 s with weapons off is counted next to its venting.

## 0.5.46 - 2026-11-14

- Guns and missiles with charges: Capped at the magazine plus what regenerates in a 90 s fight. Regeneration was counted twice (Autopulse 450, now 350; slow-regenerating missiles 1.5 to 2 times too high).
- Lidar Array: While active, hardpoint ballistic and energy guns fire faster and turrets and beams pause (hardpoints x1.28, the rest x0.66). Also for the Knights of Ludd versions.
- Random Assortment of Things: Chronos conversion and Chronos cores cap non-missile base range at 500/600/700 by size, then x0.8.
- Weapon range hullmods: Seeker lenses (+200/+300/+800 to seeker weapons), Adaptive Trajectory Analyzer (+50%) and Optimized Targeting Core (+75%) on archaic weapons, Dawnstar Lacerator (+200). New rule kind `weapon_range`.
- Hard-flux beams: Added Intrepid's Neutron Autolance, CGR Onslaught's beam and the Dawnstar beams.
- Test fits: The test ship carries the real ship's id. IndEvo Forge World Experiment stats and Starship Legends traits now show, and IndEvo no longer stores an entry per test.
- Emergent Threats: Drones only also when Adaptive Drone Bay is fitted. Drone Tactics exempts a ship only with AI Subsystem Integration as an s-mod or the Abomination Interface.

## 0.5.45 - 2026-11-14

- Beams with charges: Sustained damage is capped at a charge's damage times charges a second. A burst beam spends one per burst.
- Beams with several rays: Armor hit strength is split between the rays (Kaleidoscope 5, Strahlhammer and Fauchard 2).
- Hydra and other MIRVs with DEM warheads: Armor hit strength comes from the warhead's payload beam (250, was 500).
- Hull repair: Field Repair Nanites, Adaptive Entropy Arrester and IX Entropy Arrester count their repair as extra hull. Elite Combat Endurance counts 0.5% of hull a second, at most 2000 or half the hull a fight.
- Reactive Combat Shields: Counted as shield damage taken x0.8.
- Emitter diodes and Laser Collimator: Their beams count as hard flux on shields. They were scored by their penalties only.
- Trinity Worlds: Weapon range x0.9 on its hulls.
- Missile reload systems: Fast Missile Racks and the UAF and A_S-F versions give launchers more volleys a fight (about x1.5).
- Fleet roles: Bays with built-in wings no longer make a ship a carrier (Venture, Apex).
- Rules: Added hull_regen, shield_taken, beams_hard and range_mult.

## 0.5.44 - 2026-11-14

- Phase ships: Fixed 89 hulls with a damper or flak defense (Vanguard, Invictus and others) being scored as phase ships. They can take Heavy Armor and other non-phase hullmods, and their role and survival are scored as normal ships.
- Ship systems: Scored from a new table (`jao_systems.csv`, 79 rows). Lidar Array +35% ballistic and energy range, missile forges extra magazines, fighter feeds and reserve wings, flux shunts, and the mod copies of the vanilla systems. Accelerated Ammo Feeder copies are matched by their script. High Energy Focus is x1.115, was x1.075.
- Officers: The test ship carries the real captain. Ships with an officer no longer get Support Doctrine; officer-only fleet skills (Wolfpack, Carrier Group, Cybernetic Augmentation) count. Officer placement values follow.
- Support Doctrine: Its 1.5 flux a second per weapon OP counts for every weapon of the fit on ships without an officer. It counted only kept weapons.
- Armor: Armor counted for damage reduction follows the ship's effective armor bonus (UAF Supercap x0.5 on 16 hulls, Imperial Armor Package, TBJ Hek).
- Time rate: Ships with a faster time rate (timeflow hulls and hullmods) fire, dissipate and move faster in the score.
- Ammo bonuses: Flat bonuses (RAT Missile Reserves +2) count per 10 rounds. They were read as x3.

## 0.5.43 - 2026-11-14

- United Aurora Federation: Fixed Secondary Focus. UAF's code gives a fixed bonus to every cruiser or capital with it: rate of fire +13%, damage +6.5%, weapon flux -11%, projectile speed +11%. The fitted guns don't change it. 0.5.37 scored it per gun, which was wrong.
- Weapon effects: 55 rows added for A_S-F, SEEKER and Valkyrians weapons.
- Hullmods: 25 rows added or fixed for Arma Armatura, UAF and Tahlan. Arma Armatura rows with no stat effect are no longer used as filler.
- Rules: 12 added (hullmods a hull removes; Tahlan Quantum Link Device stays, its removal takes the CIEVE officer off the ship).
- SEEKER: Glare and Ravager interference set to MILD, matching SEEKER's own settings.

## 0.5.42 - 2026-11-14

- Emergent Threats: Fixed AO's test fits using up Synthesis cores. Adaptive Tactical Core takes one from cargo when an uncaptained ship is checked; AO no longer adds it.
- Weapon EMP: Now valued. EMP on hull hits keeps the target's weapons down for their repair time, which cuts its fire at this ship. Only the share beyond what the damage alone does counts.
- Beams: Soft flux on shields counts after shield efficiency, against 0.6 of the target's dissipation. It was the whole dissipation, which counted one or two beams as nothing against shields.
- Arcs and armor extras: Counted at the share of fire that lands. They were counted in full.
- Breach SRM: Its 250 armor damage per hit now counts. Finite missiles skipped it.
- Effect rows: `softFluxOnShields FALSE` now turns soft flux off.
- Weapon effects: 14 rows added and 5 fixed for vanilla, Threat Tech, Secrets of the Frontier, AotD, IndEvo, armaa, JAA, CFT and Ridiculous Weapons weapons.
- AotD: Entropy Lance is never fitted. The AI fires it only at 80% flux and it shuts off shields and other weapons while firing.
- Emergent Threats: 41 hullmod rows fixed, 27 rules added (hullmods a hull removes, fighter bonuses, Adaptive Drone Bay drones only). Abyssal Entropy Projector scored as 2/2/3/4 arcs of 300 energy every 10 s.

## 0.5.41 - 2026-11-14

- Weapon effects: 112 rows added and 6 fixed from a code read of Tahlan, Diable, Emergent Threats, RAT, Imperium, Stardust, Knights of Ludd, Ship/Weapon Pack, UAF, Yunru, Roider and TTE weapons (`jao_weapon_effects.csv`, 185 rows).
- Tachyon Lance: Fixed its EMP arcs to 0.62 a second. Its firing cycle with the cooldown is 6.5 s.
- Tahlan: Deathgaze, Strahlhammer and Strahlblick per-second effects fixed to their full firing cycle. They were counted 1.7 to 3.5 times too high.
- Tahlan: Manannan is never fitted. On a ship without its unlock it deals 50000 damage to its own ship.
- Hullmods: 63 rows added and 30 fixed (`jao_hullmods.csv`). Combat-only effects are marked so the stats don't count them.
- Rules: 39 rules added: hullmods a hull's own script removes, items AO must not remove (Roider, Yunru Quickstart, SWP Extreme Modifications, Ship Mastery override), fighter effects (`wing_mult`).
- Hullmods: Incompatibility now checks both hullmods' rows.

## 0.5.40 - 2026-11-14

- Hullmods that deal damage: Scored as weapons without a mount (`jao_hullmod_damage.csv`). Shrouded Lens: 75 energy 1/2/3/4 times a second by hull size, range 400, hits missiles too. Shrouded Thunderhead: Rift Lightning of 200/300/400/500 energy on targets the ship's non-beam weapons just hit, rate from the fit's hit rate. Both cost 1 flux per damage.
- Use Shrouded hullmods: Added to the settings, off by default. Off: Shrouded hullmods are never added; ones already on a ship stay. On: they are scored and used, and their +50% crew casualties are accepted. A fleet with a Shrouded hullmod makes the Luddic Path, the Luddic Church and the Knights of Ludd hostile when they see it.
- Optimize fleet and Order fleet weapons: Fixed the game freezing while big fleets are planned. Planning takes turns with the game between frames, so the progress line keeps updating even when one ship takes seconds (IX Paragon: about 20 s).
- Random Assortment of Things: Fixed Optimize fleet and Optimal removing RAT alterations, which lost the installed item.
- Docs: The GitHub page keeps the README and these patch notes. The other guides are removed.

## 0.5.39 - 2026-11-14

- Optimize fleet: Added Place officers, a box in the Optimize fleet panel (off by default, saved per game). It moves each officer to the ship where they add the most to the build score. The fits are planned for the new captains. Changing the box plans the fleet again.
- Place officers: The player, AI cores and unremovable officers stay where they are. Automated, locked and mothballed ships, the flagship and civilian ships are left out.
- Place officers: An officer moves only when the new ship gains more than 3% over staying.

## 0.5.38 - 2026-11-14

- Threat fragment weapons: Scored by the ship's fragment swarm. The swarm holds 20/40/60/100 fragments and regrows 1/2/3/5 a second by hull size. Seeker Fragment uses 2 a second, Kinetic Fragments 1, Unstable Fragment 0.5, Defabrication Swarm 1.2. Weapons past the supply count less.
- Threat fragment weapons: Score nothing on a ship without a fragment swarm, Voltaic Discharge included.
- Kinetic Fragments: Counts the 4 fragments that fly with each missile, 100 kinetic each.
- Fragment Swarm: Never removed, never added and never built in by the mod.
- Abyssal Glare: Counts its rift explosions at the rate on player ships, 100 energy about every 0.5 s.
- Hungering Rift: The game allows 10 rifts at once per battle. Past 3 launchers in the fleet, each launcher counts less.
- Tachyon Lance: Fixed its EMP arcs counting at 4 a second. One burst every 2.5 s gives 1.6 a second.
- Hullmods: Hullmods the game's own autofit never applies are never added.

## 0.5.37 - 2026-11-14

- United Aurora Federation: Fixed Secondary Focus going on ships as spare-OP filler. It is scored from the fit's medium and large guns by slot type.
- Spare OP: Hullmods with no effect on the score are the last choice for leftover OP, after fleet hullmods and bigger weapons.

## 0.5.36 - 2026-11-14

- Emergent Threats: Fixed AI Subsystem Integration being built in on every warship. The mod no longer builds it in. You still can.
- Emergent Threats: Fixed carriers with AI Subsystem Integration built in getting crewed wings (Drone Bay Malfunction). They get uncrewed wings only.
- Rules: Added never_smod and drones_only to `jao_rules.csv`.

## 0.5.35 - 2026-11-14

- Optimize fleet: Spends story points down to Story points to keep. Fixed it stopping at 2 per run.
- Story points per Optimize fleet: Default 0, was 2. 0 = no limit.
- Story points to keep: Default 5, was 3.

## 0.5.34 - 2026-11-14

- Optimize fleet: Fixed civilian ships taking the per-run story points before warships. Warships are planned first.
- S-mod note: Fixed the note naming the story point reserve when Story points per Optimize fleet was the limit.
- Optimize fleet panel: Names the per-run cap when no s-mods are built.

## 0.5.33 - 2026-11-14

- Debug: Added Remove all s-mods and refund story points to the LunaLib menu (F3). Turned on during a game, it removes every s-mod from every ship in the fleet, modules included, and returns one story point per s-mod. Built-in hullmods lose their s-mod bonus. Bonus XP is kept. Runs once per switch to On.

## 0.5.32 - 2026-11-14

- S-mods: Picked for the ship without the d-mods restoration removes. D-mods built into the hull stay (Ill-Advised Modifications on the Colossus Mk.II and Luddic Path hulls). Weapons, vents and ordinary hullmods still count every d-mod.
- Fit log: The s-mod note names the d-mods left out.

## 0.5.31 - 2026-11-14

- Surveying Equipment: Added only while the fleet's survey supply reduction is below the sector's need. The need brings 90% of the planets not yet fully surveyed to the 5-supply floor. A fully surveyed sector needs none.
- Treasure Hunt Package: Added only while the fleet's boost is below 2x the median reward (35 with Treasure Hunt 2.3.1).
- High Resolution Sensors: Added only while one more adds at least half its own range to the fleet's sensor bonus.
- Burn hullmods: Added only on civilian ships slower than the slowest warship.
- Fleet needs: Apply to logistics fits and built-in fleet-wide s-mods, in a single fit and in Optimize fleet. Other mods' hullmods with the same effect follow the same rule.
- Fit log: Lists skipped utility hullmods and the fleet totals.

## 0.5.30 - 2026-11-14

- Story points: With 5 story points and the new defaults, one Optimize fleet builds 2 s-mods and keeps 3.
- S-mods per fit: Renamed from S-mods per ship. Default 1, was 3.
- Story points to keep: Default 3, was 0.
- Story points per Optimize fleet: Added. Default 2. One Optimize fleet spends at most this many, biggest ships first.
- Civilian ships: build in fleet-wide hullmods: Default off, was on.
- Optimize fleet panel: Shows the per-run cap next to the story points kept.
- Existing settings: Values already saved in LunaLib stay as set.

## 0.5.29 - 2026-11-13

- Officer skills: The captain's ship skills count in every fit, elite effects included. Ships without a captain score as before.
- Officer skills: Optimize fleet and Order fleet weapons use each ship's own captain. The flagship uses the player's skills. AI cores on automated ships count as captains.
- Ordnance Expertise: Adds 1.5 dissipation per OP of weapons and wings in the fit, and 20 capacity per OP when elite.
- Point Defense: +50% damage to missiles and fighters and the elite +200 point-defense range raise point-defense value.
- Target Analysis: Damage bonuses by target size shorten the time to kill each target size.
- Energy Weapon Mastery: Energy weapons gain up to +30% damage within 600 range, scored at half flux. The elite -10% energy weapon flux counts.
- Missile Specialization: Ammo, rate of fire, damage and missile hit points count.
- Field Modulation: Shield damage taken counts. The elite hard flux dissipation with shields up raises staying power.
- Systems Expertise: Shorter cooldowns raise the value of Accelerated Ammo Feeder and High Energy Focus. The elite damage reduction counts.
- Helmsmanship, Damage Control, Impact Mitigation, Combat Endurance, Gunnery Implants: Speed, handling, damage taken, peak time, CR, range and recoil effects count.
- Polarized Armor: The 90% armor cap counts. Its speed and EMP resistance count at half hard flux. The elite vent rate counts.
- Not scored: Missile ammo regeneration, damage to and from weapons and engines, overload time, phase cloak upkeep and cooldown, target leading, the elite zero-flux boost, hull regeneration and repairs under fire.
- CR model: CR loss past peak time follows the ship's own rate (Combat Endurance, Fragile Subsystems).
- Fit log: Lists the captain skills applied to each fit.

## 0.5.28 - 2026-11-13

- Compatibility: The game version in mod_info is 0.98.5a-RC4. TriOS no longer marks the mod incompatible. 0.98a still loads it.
- Install: The installed AutoOutfitting.version matches the installed version. TriOS no longer offers an update for a version already installed.

## 0.5.27 - 2026-11-13

- Order fleet weapons: Added Random Assortment of Things settlement orders. A Frontiers settlement with Ordnance Manufacturing takes the biggest ships' items while its budget lasts, at its prices (20% over base), paid when ordered.
- Order fleet weapons: With custom production too, the rest of the order goes there. Without Heavy Industry or Orbital Works, the settlement takes what fits its budget and the rest is ordered next time.
- Order fleet weapons: The settlement's storage and its open orders count as owned stock.
- Order panel: Shows the settlement's share, its budget, its monthly refill and the delivery time. The item list splits into Settlement and Custom production.
- Settings: Added RAT settlement orders (On).

## 0.5.26 - 2026-11-12

- Optimize fleet: Fixed ships off the refit screen skipping the CR loss of an in-space refit. Every changed ship loses the same CR as on the refit screen.
- Optimize fleet: The panel shows each ship's CR loss before Apply to all ships.
- AI Tweaks: Fixed Strip and Optimize fleet removing its five 0-OP hullmods.
- Priority weapons: Fixed Respect priority weapons having no effect. Doctrine priority weapons and fighters win a mount when they score within 1% of the best choice.
- Market prices: Added the setting Minimum gain to buy (1% per 10,000 credits). A market weapon or LPC must make the ship that much stronger than owned items. Survival mode prices weapons x10 and LPCs x5.
- Hullmod data: Fixed 4 duplicate rows in `jao_hullmods.csv` (Expanded Deck Crew, Insulated Engine Assembly, Recovery Shuttles, Solar Shielding).
- Expanded Deck Crew: Fixed it being refused on automated carriers such as the Blinding-class.
- Recovery Shuttles: Fixed the 0.98.5a note. Only automated ships are refused.
- Escort Package: Added a value as an s-mod. 0.98.5a: shield and armor damage taken -20% on destroyers and -10% on cruisers. 0.98a: destroyer shields only.
- CR model: Changed the malfunction thresholds to the game's values for each ship. The fit log names the 0.98.5a risk tier (Low, Serious, Critical).
- Docs: Fixed the design notes on the Auto style and officer skills. Officer skills are not counted in fits.
- README: Lists Starsector 0.98a and 0.98.5a.

## 0.5.25 - 2026-11-12

- Version Checker: Added AutoOutfitting.version. TriOS and MagicLib show the installed and latest version.
- Docs: Rewrote all docs at half length.
- Mod info: Shorter description.

## 0.5.24 - 2026-11-12

- Starsector 0.98.5a: Added support. The same jar works on 0.98a and 0.98.5a.
- Phase Anchor: Value follows the game's dissipation and weapon recharge bonus while phased. 0.98a: x2, score bonus 0.12. 0.98.5a: x1.5, score bonus 0.09. Adaptive Phase Coils stays at 0.10.
- Crew salary: With Allow hullmods with drawbacks off, a hullmod that raises crew salary or crew losses counts as a drawback. On 0.98.5a this covers Safety Overrides.
- D-mods: Degraded Shields, Faulty Power Grid, Malfunctioning Comms and Damaged Flight Deck use the ship's live stats. Weapon durability is not scored.

## 0.5.23 - 2026-11-12

- Starsector 0.98.5a: Fixed loading. The mod's stand-in ship has the six new `ShipAPI` methods.

## 0.5.22 - 2026-11-12

- Name: Renamed to Auto Outfitting. Folder `Auto Outfitting`, zip `AutoOutfitting.zip`, repository [Mjolniar/auto-outfitting](https://github.com/Mjolniar/auto-outfitting). Mod id `jonahs_auto_outfitting` is unchanged, so saves, LunaLib settings and ship locks keep working.
- Updating: Delete the old mod folder in `mods/` before extracting this version.

## 0.5.21 - 2026-11-11

- Locked ships: Added Lock this ship and Unlock this ship buttons on the refit screen. Optimize fleet and Order fleet weapons leave a locked ship as it is and do not use its weapons for other ships.
- Locked ships: It still counts toward the fleet's balance. Optimal fit still works on it.
- Locked ships: See [The fleet buttons](fleet-tools.md#locked-ships).

## 0.5.20 - 2026-11-11

- Settings page: Fixed a crash opening the LunaLib page. "Lean on community weapon ratings" and "Rare weapon bonus" used a single % sign, now %%.

## 0.5.19 - 2026-11-11

- Empty mounts: An empty or under-used mount costs up to 1.0 of the fit score (was 0.5). Mount size left empty with every mod's weapons in stock: 17% to 7%.
- Tahlan Shipworks and Diable Avionics: Added script effects for 38 weapons. Project Silk is rated on its arc damage, 0.75 of listed damage.
- `jao_weapon_effects.csv`: Added columns extraDamage, extraType, extraChance, extraOnShields, extraPerSecond, damageMult, fluxMult and selfFluxPerShot.
- Tahlan hullmods: Legio Infernalis ships get no Unstable Injector. Stahlherz and Glanzwurf get no Safety Overrides. Added rule kind `removed_by` in `jao_rules.csv`.
- Manannan (Tahlan): Never used. Firing it before its quest flag is set deals 50,000 damage to its own ship.
- Ship Mastery System: Turn off its "S-mod autofit option" in LunaLib settings. With it on, its autofit replaces Optimal fit.

## 0.5.18 - 2026-11-06

- Civilian ships: Fixed s-mods and built-in hullmods counting against the limit of two logistics hullmods. Leftover OP goes to Reinforced Bulkheads, then Blast Doors.

## 0.5.17 - 2026-11-06

- Civilian ships: Removed vents and capacitors.
- Civilian ships: Added setting Civilian ships: build in fleet-wide hullmods (on). With Build in s-mods ticked, cruisers, capitals and salvage rigs build in Treasure Hunt Package (with the Treasure Hunt mod), Surveying Equipment, High Resolution Sensors and Burn speed, in that order.
- Treasure Hunt Package: Placed right after cargo, fuel or berths on every civilian ship.
- Salvage rigs: Fixed rigs with a built-in Salvage Gantry not being recognized.

## 0.5.16 - 2026-11-06

- Free wings: A wing that costs 0 OP is valued at what it does. Was rated as 10 OP. Mining Pod bays in the test fleet: 6 to 1.

## 0.5.15 - 2026-11-06

- Phase ships: Adaptive Phase Coils and Phase Anchor are valued on phase hulls. Survival grows with flux capacity.

## 0.5.14 - 2026-11-06

- Armor: Valued as cutting each hit by hit / (hit + armor). Heavy Armor goes on heavily armored hulls such as the Onslaught and Paragon.

## 0.5.13 - 2026-11-06

- Search: Runs twice (biggest mounts first, then smallest first) and keeps the better fit. Tries pairs of big mounts and trades between hullmods. A mount is left empty only when filling it costs more than about 2%.

## 0.5.12 - 2026-11-06

- Doctrine personality: Ships without an officer are fitted for the personality from the doctrine aggression slider.
- Shield Conversion - Omni: Small bonus on slow, low-tech, front-shielded ships.
- Charged guns: Autopulse, Thermal Pulse Cannon and Storm Needler count the burst from stored charges. Expanded Magazines is valued on those ships.

## 0.5.11 - 2026-11-06

- Scoring: Loadouts are scored by how the game's AI fights, read from the game's combat code.
- Missiles: HE torpedoes and rockets are priced against armor like guns. Unguided torpedoes count only against slow, big targets. Enemy point defense shoots down weak missiles.
- Shields and flux: Shields use 80% of flux capacity. AI ships get dissipation to 1.25x their weapons' flux before capacitors.
- Aiming and point defense: Only the main weapon group is held back against shields. Large slow turrets cannot track frigates.
- Carriers: Escort only when about two thirds of wings are fighters, interceptors or support. The shortest-range wing caps strike range.
- Lean on community weapon ratings: Added setting (on). Of two weapons that score about the same, the one rated higher for AI ships (Grievous69's 0.98a tier lists) wins. Moves a value by about 5% at most.

## 0.5.10 - 2026-11-06

- Max CR: Fits are priced by each ship's max CR (skills, hullmods, d-mods), minus the plague the fit carries.
- D-mods: Added Damaged Flight Deck, Malfunctioning Comms, Defective Manufactory, Damaged Weapon Mounts and Ill-Advised Modifications.
- Optimize fleet: Reports how many ships have d-mods.

## 0.5.9 - 2026-11-06

- Optimize fleet: Fits civilian ships with cargo, fuel, burn, sensors, surveying and salvage hullmods and no weapons. Their weapons return to stock.

## 0.5.8 - 2026-11-05

- Use items you can only get with cheats: Added setting (off). Console-only weapons and LPCs are left out of fits, Optimize fleet and orders.

## 0.5.7 - 2026-11-05

- Launchers: Count for at most what they can fire within the fight length.

## 0.5.6 - 2026-11-05

- Yunru's Let's Bayblade!: Never added. Speed and handling count only up to 1.5x speed and 2x handling.
- Inverted Reverse Thrusters: Counts as a hullmod with a drawback.
- 0-OP weapons: Built-in and fighter guns do not go in ordinary mounts.

## 0.5.5 - 2026-11-05

- `jao_rules.csv`: Fixed only the last row of each rule kind applying.

## 0.5.4 - 2026-11-05

- Optimize fleet: Builds s-mods only with Build in s-mods ticked (off by default). Removed the "Optimize fleet builds s-mods" setting.

## 0.5.3 - 2026-11-05

- Order panel: Shows what Auto Colonies covers. Auto Colonies 0.2.39 plans producers only for goods no colony makes.

## 0.5.2 - 2026-11-05

- Other mods' scripts: Seeker plague hulls (the Guru) fly only plague LPCs. Trinity Worlds hulls fly only Nimbus drones. Wings you cannot buy or drop stay in their bays.
- Installer hullmods: Yunru's Install hullmods and other zero-OP installers are not added.
- AoTD orders: List what they take from your colonies and flag what no colony makes.

## 0.5.1 - 2026-11-05

- Optimize fleet: Fixed carriers left without fighters. Added its own button under Order fleet weapons.

## 0.5.0 - 2026-11-05

- Optimize fleet: Added button. Plans every combat ship together from ship contents, cargo and storage where docked, balancing anti-shield, armor-cracking and fighter roles. Refits all ships (s-mods with story points, leftovers to storage).
- Order fleet weapons: Uses the same plan.

## 0.4.1 - 2026-11-03

- Fighters: Rated against community picks (Broadsword, Dagger, Spark or Wasp, Xyphos or Sarissa). Wings that stay by their carrier count as support.
- Carriers and phase ships: Capacitors first.

## 0.4.0 - 2026-11-03

- Fighters: Rated against a reference wing per role (Broadsword for fighters, Dagger for bombers).
- Optimal: Balances fighter roles, repeated wings and anti-shield against anti-armor across the fleet.
- Valkyrian Bryncore: Hullmod weapon-cost discounts count.
- Spare OP after Confirm: Goes into vents and capacitors.

## 0.3.0 - 2026-11-02

- Weapons: Real weapons in every mount. No 1-OP fillers or small guns in big mounts.
- Loadouts: Matched weapon sets in one range band, within the game's 7 weapon groups.

## 0.2.1 - 2026-11-02

- Optimal: Added goal on the refit screen's autofit list.
- S-mods: Added optional s-mods. Story points are spent on Confirm.
- Order weapons for fleet: Added button. Queues missing weapons in custom production or Ashes of the Domain's.
- Requirements: No required mods. LunaLib adds the settings menu. Otherwise use `data/config/jonahs_auto_outfitting.json`.
