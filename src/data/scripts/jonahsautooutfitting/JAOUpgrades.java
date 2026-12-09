package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.util.Misc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Extra System Reloaded upgrade levels for Optimize fleet (0.5.114, user 12/09: "support for extra systems bay",
 * "auto upgrading ships", "prioritizing player ship/capitals", "configurable parameters ... what should be prioritized
 * and for what ships in what order"). "Buy upgrade levels" in the Optimize fleet panel, off by default, shown with ESR.
 *  - Only at a friendly market with a spaceport (ESR's Extra Systems bay), like augments.
 *  - Credits: what the credit limit has left after shop items, s-mod changes and d-mod repairs. Prices are ESR's for this
 *    market (shipyard discount included). With "Pay with materials too" the bill is ESR's materials method: part of the
 *    price in commodities from cargo and storage, the rest in credits.
 *  - Ships: the planned warships (and civilians when ticked) whose type box is on, not locked or mothballed, in the order
 *    the setting picks: flagship first then biggest (default), biggest first, smallest first, flagship only, or best gain
 *    per credit across the fleet.
 *  - Which upgrade: with "Upgrades to buy, in order" empty, the level whose gain in the ship's build score per credit is
 *    highest, and it has to add jao_esrMinGain per 10,000 credits. With a list, only the listed upgrades, the first one
 *    first, up to the cap, gain or no gain (the fleet upgrades add nothing a build score sees).
 *  - Caps: the highest level setting (0 = ESR's own maximum), one per hull size when set, levels per ship per run, ESR's
 *    own rules (appliesTo), and overclock levels past ESR's maximum only with the panel box on, one story point each
 *    from what the s-mod planner left above the reserve.
 *  - Apply buys after the refit and the d-mod repairs, each level checked again against the ship's level and the bill.
 */
final class JAOUpgrades {
    /** Sector persistent data keys (per save). */
    static final String BUY = "jao_esrBuy", MATERIALS = "jao_esrMaterials", OVERCLOCK = "jao_esrOverclock";
    static final String TYPE_FRIGATES = "jao_esrFrigates", TYPE_DESTROYERS = "jao_esrDestroyers", TYPE_CRUISERS = "jao_esrCruisers",
            TYPE_CAPITALS = "jao_esrCapitals", TYPE_CIVILIAN = "jao_esrCivilian";
    /** Ship order settings (jao_esrOrder). */
    static final int FLAGSHIP_THEN_BIGGEST = 0, BIGGEST = 1, SMALLEST = 2, FLAGSHIP_ONLY = 3, BEST_GAIN = 4;

    static boolean buy() { return flag(BUY, false); }
    static boolean materials() { return flag(MATERIALS, false); }
    static boolean overclock() { return flag(OVERCLOCK, false); }

    private static boolean flag(String key, boolean def) {
        try {
            Object o = Global.getSector().getPersistentData().get(key);
            return o instanceof Boolean ? (Boolean) o : def;
        } catch (Throwable t) { return def; }
    }

    /** Whether ships of this type get levels (warship sizes on, civilian off, until the player sets them). */
    static boolean typeOn(HullSize size, boolean civilian) {
        if (civilian) return flag(TYPE_CIVILIAN, false);
        if (size == null) return true;
        switch (size) {
            case FRIGATE: return flag(TYPE_FRIGATES, true);
            case DESTROYER: return flag(TYPE_DESTROYERS, true);
            case CRUISER: return flag(TYPE_CRUISERS, true);
            case CAPITAL_SHIP: return flag(TYPE_CAPITALS, true);
            default: return true;
        }
    }

    /** The level cap for this hull size: the per-size setting, else the general one, else ESR's maximum (plus overclock levels when on). */
    static int cap(HullSize size, boolean overclock) {
        int esrMax = JAOEsr.maxLevel();
        int c = JAOSettings.esrMaxLevel > 0 ? JAOSettings.esrMaxLevel : esrMax + (overclock ? JAOEsr.overclockLevels() : 0);
        int bySize = 0;
        if (size != null) switch (size) {
            case FRIGATE: bySize = JAOSettings.esrMaxFrigate; break;
            case DESTROYER: bySize = JAOSettings.esrMaxDestroyer; break;
            case CRUISER: bySize = JAOSettings.esrMaxCruiser; break;
            case CAPITAL_SHIP: bySize = JAOSettings.esrMaxCapital; break;
            default: break;
        }
        if (bySize > 0) c = bySize;
        if (!overclock) c = Math.min(c, esrMax);
        else c = Math.min(c, esrMax + JAOEsr.overclockLevels());
        return Math.max(0, c);
    }

    static String orderName(int order) {
        switch (order) {
            case BIGGEST: return "biggest ships first";
            case SMALLEST: return "smallest ships first";
            case FLAGSHIP_ONLY: return "your flagship only";
            case BEST_GAIN: return "whichever level adds the most per credit, fleet-wide";
            default: return "your flagship first, then the biggest ships";
        }
    }

    /** One planned level. */
    static final class Buy {
        final FleetMemberAPI member;
        final String id;
        /** The level bought (the ship's level + 1 at planning). */
        final int level;
        final int credits;
        final Map<String, Integer> goods;
        final boolean overclock;
        final float gain;

        Buy(FleetMemberAPI member, String id, int level, int credits, Map<String, Integer> goods, boolean overclock, float gain) {
            this.member = member; this.id = id; this.level = level; this.credits = credits; this.goods = goods; this.overclock = overclock; this.gain = gain;
        }
    }

    final JAOFleetPlan fleet;
    final CargoAPI cargo, storage;
    final MarketAPI market;
    final boolean materials, overclock;
    final int order;
    /** Ships in buying order, with each one's plan. */
    final List<JAOFleetPlan.ShipPlan> ships = new ArrayList<>();
    /** Credits the plan may still spend, and story points for overclock levels. */
    double credits;
    int storyPoints;
    /** Commodities the plan takes (id -> units), for the summary. */
    final Map<String, Integer> goodsTotal = new TreeMap<>();
    final List<Buy> buys = new ArrayList<>();
    /** Member id -> planned levels (only upgrades that change), for the model and the summary. */
    final Map<String, Map<String, Integer>> target = new LinkedHashMap<>();
    /** "Ship: Weapons 2 -> 4, Flux Grid 0 -> 1" lines. */
    final List<String> lines = new ArrayList<>();
    double spent;
    int spPlanned;
    boolean done;
    /** Why nothing was bought on ships that got nothing (one line). */
    String note;

    // planning state
    private int shipIndex;
    private int cells, cellsDone;
    private final Map<String, Integer> perShip = new LinkedHashMap<>();
    private float[] base;
    /** Candidate gains per ship and upgrade (NaN: not scored yet, negative: not a candidate). */
    private float[][] gain;
    private int[][] price;
    private boolean[] baseDone;

    JAOUpgrades(JAOFleetPlan fleet, CargoAPI cargo, CargoAPI storage, MarketAPI market, double credits, int storyPoints) {
        this.fleet = fleet;
        this.cargo = cargo;
        this.storage = storage;
        this.market = market;
        this.materials = materials();
        this.overclock = overclock();
        this.order = JAOSettings.esrOrder;
        this.credits = Math.max(0, credits);
        this.storyPoints = overclock ? Math.max(0, storyPoints) : 0;
        List<JAOFleetPlan.ShipPlan> all = new ArrayList<>();
        for (JAOFleetPlan.ShipPlan s : fleet.ships) {
            FleetMemberAPI m = s.member;
            if (s.locked || s.keep || m == null || m.isFighterWing() || m.isMothballed()) continue;
            if (!typeOn(m.getHullSpec().getHullSize(), s.civilian)) continue;
            if (order == FLAGSHIP_ONLY && !m.isFlagship()) continue;
            all.add(s);
        }
        Comparator<JAOFleetPlan.ShipPlan> bySize = Comparator.comparingInt((JAOFleetPlan.ShipPlan s) -> -s.member.getHullSpec().getHullSize().ordinal())
                .thenComparing(s -> -s.member.getDeploymentPointsCost()).thenComparing(s -> s.name).thenComparing(s -> s.member.getId());
        switch (order) {
            case BIGGEST: all.sort(bySize); break;
            case SMALLEST: all.sort(bySize.reversed()); break;
            default: all.sort(Comparator.comparingInt((JAOFleetPlan.ShipPlan s) -> s.member.isFlagship() ? 0 : 1).thenComparing(bySize)); break;
        }
        ships.addAll(all);
        int n = ships.size(), u = JAOEsr.UPGRADE_IDS.length;
        base = new float[n];
        baseDone = new boolean[n];
        gain = new float[n][u];
        price = new int[n][u];
        for (float[] g : gain) Arrays.fill(g, Float.NaN);
        cells = n * (u + 1);
        done = n == 0 || this.credits <= 0;
        if (done) finish();
    }

    /** Ids the settings allow: the pick list when set, else every id not skipped. */
    private static List<String> allowed() {
        List<String> out = new ArrayList<>();
        if (JAOSettings.esrPick.length > 0) {
            for (String id : JAOSettings.esrPick) if (Arrays.asList(JAOEsr.UPGRADE_IDS).contains(id) && !out.contains(id)) out.add(id);
            return out;
        }
        for (String id : JAOEsr.UPGRADE_IDS) if (!Arrays.asList(JAOSettings.esrSkip).contains(id)) out.add(id);
        return out;
    }

    /** The level the plan gives this upgrade on this ship (its own level plus the planned ones). */
    private int plannedLevel(JAOFleetPlan.ShipPlan s, String id) {
        Map<String, Integer> t = target.get(s.member.getId());
        return t != null && t.containsKey(id) ? t.get(id) : JAOEsr.level(s.member, id);
    }

    /** Plans for about budgetMs; true when done. */
    boolean step(long budgetMs) {
        if (done) return true;
        long end = System.nanoTime() + budgetMs * 1_000_000L;
        List<String> ids = allowed();
        boolean fixed = JAOSettings.esrPick.length > 0;
        while (System.nanoTime() < end) {
            if (order == BEST_GAIN) {
                // every ship's candidates first, then the best pair fleet-wide, scored again on that ship after each buy
                int s = nextUnscored();
                if (s >= 0) { score(s, ids); continue; }
                int bs = -1, bu = -1;
                float best = 0f;
                for (int i = 0; i < ships.size(); i++) for (int u = 0; u < JAOEsr.UPGRADE_IDS.length; u++) {
                    float r = ratio(i, u, fixed, ids);
                    if (r > best) { best = r; bs = i; bu = u; }
                }
                if (bs < 0) break;
                if (!take(bs, bu)) { gain[bs][bu] = -1f; continue; }
                for (int u = 0; u < JAOEsr.UPGRADE_IDS.length; u++) gain[bs][u] = Float.NaN;
                baseDone[bs] = false;
                cells += JAOEsr.UPGRADE_IDS.length + 1;
            } else {
                if (shipIndex >= ships.size()) break;
                int s = shipIndex;
                if (hasUnscored(s)) { score(s, ids); continue; }
                int bu = -1;
                float best = 0f;
                for (int u = 0; u < JAOEsr.UPGRADE_IDS.length; u++) {
                    float r = ratio(s, u, fixed, ids);
                    if (r > best) { best = r; bu = u; }
                }
                if (bu < 0 || !take(s, bu)) {
                    if (bu >= 0) { gain[s][bu] = -1f; continue; }
                    shipIndex++;
                    continue;
                }
                for (int u = 0; u < JAOEsr.UPGRADE_IDS.length; u++) gain[s][u] = Float.NaN;
                baseDone[s] = false;
                cells += JAOEsr.UPGRADE_IDS.length + 1;
            }
            if (credits <= 0 && storyPoints <= 0) break;
        }
        boolean more = order == BEST_GAIN ? (nextUnscored() >= 0 || anyCandidate(fixed, ids)) : shipIndex < ships.size();
        if (more && System.nanoTime() >= end && credits > 0) return false;
        finish();
        return true;
    }

    private int nextUnscored() {
        for (int i = 0; i < ships.size(); i++) if (hasUnscored(i)) return i;
        return -1;
    }

    private boolean hasUnscored(int s) {
        if (!baseDone[s]) return true;
        for (float g : gain[s]) if (Float.isNaN(g)) return true;
        return false;
    }

    private boolean anyCandidate(boolean fixed, List<String> ids) {
        for (int i = 0; i < ships.size(); i++) for (int u = 0; u < JAOEsr.UPGRADE_IDS.length; u++) if (ratio(i, u, fixed, ids) > 0f) return true;
        return false;
    }

    /** Scores one cell of ship s: its base, then each upgrade's next level. */
    private void score(int s, List<String> ids) {
        JAOFleetPlan.ShipPlan sp = ships.get(s);
        Map<String, Integer> have = target.getOrDefault(sp.member.getId(), new LinkedHashMap<>());
        try {
            if (!baseDone[s]) {
                base[s] = fleet.scoreWithUpgrades(sp, have);
                baseDone[s] = true;
                cellsDone++;
                return;
            }
            for (int u = 0; u < JAOEsr.UPGRADE_IDS.length; u++) {
                if (!Float.isNaN(gain[s][u])) continue;
                String id = JAOEsr.UPGRADE_IDS[u];
                cellsDone++;
                int level = plannedLevel(sp, id);
                int cap = cap(sp.member.getHullSpec().getHullSize(), overclock);
                int perRun = JAOSettings.esrPerShip;
                if (!ids.contains(id) || level >= cap || !JAOEsr.upgradeApplies(sp.member, id)
                        || (perRun > 0 && perShip.getOrDefault(sp.member.getId(), 0) >= perRun)) { gain[s][u] = -1f; price[s][u] = Integer.MAX_VALUE; return; }
                int p = JAOEsr.price(sp.member, id, level + 1, market);
                price[s][u] = p;
                if (p == Integer.MAX_VALUE) { gain[s][u] = -1f; return; }
                if (!JAOEsr.combatUpgrade(id)) { gain[s][u] = 0f; return; }
                Map<String, Integer> with = new LinkedHashMap<>(have);
                with.put(id, level + 1);
                float g = fleet.scoreWithUpgrades(sp, with) - base[s];
                gain[s][u] = Math.max(0f, g);
                return;
            }
        } catch (Throwable t) {
            Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: upgrade planning couldn't score " + sp.name, t);
            baseDone[s] = true;
            Arrays.fill(gain[s], -1f);
        }
    }

    /**
     * How good the next level of upgrade u on ship s is: gain per 10,000 credits over the minimum (0 or less: not taken).
     * With a fixed list, the list position decides (first listed first) as long as the level is allowed and affordable.
     */
    private float ratio(int s, int u, boolean fixed, List<String> ids) {
        float g = gain[s][u];
        if (Float.isNaN(g) || g < 0f) return 0f;
        int p = price[s][u];
        if (p == Integer.MAX_VALUE || p > credits + 0.5) return 0f;
        String id = JAOEsr.UPGRADE_IDS[u];
        int level = plannedLevel(ships.get(s), id);
        if (level >= JAOEsr.maxLevel() && storyPoints <= 0) return 0f;
        if (fixed) return 1000f - ids.indexOf(id);
        float rel = base[s] > 0f ? g / base[s] : 0f;
        float per10k = rel * 10000f / Math.max(1f, p);
        return per10k >= JAOSettings.esrMinGain && per10k > 0f ? per10k : 0f;
    }

    /** Plans the next level of upgrade u on ship s; false when the bill can't be made or paid from what's planned. */
    private boolean take(int s, int u) {
        JAOFleetPlan.ShipPlan sp = ships.get(s);
        String id = JAOEsr.UPGRADE_IDS[u];
        int level = plannedLevel(sp, id);
        boolean oc = level >= JAOEsr.maxLevel();
        if (oc && storyPoints <= 0) return false;
        int p = price[s][u];
        Object bill = JAOEsr.bill(id, p, materials);
        if (bill == null) return false;
        int c = JAOEsr.billCredits(bill);
        if (c == Integer.MAX_VALUE || c > credits + 0.5) return false;
        Map<String, Integer> goods = new TreeMap<>(JAOEsr.billGoods(bill));
        // the goods have to be there over what earlier levels already take
        for (Map.Entry<String, Integer> e : goods.entrySet()) {
            float have = 0f;
            try { have += cargo.getCommodityQuantity(e.getKey()); } catch (Throwable ignored) { }
            try { if (storage != null) have += storage.getCommodityQuantity(e.getKey()); } catch (Throwable ignored) { }
            if (have - goodsTotal.getOrDefault(e.getKey(), 0) < e.getValue()) return false;
        }
        credits -= c;
        spent += c;
        for (Map.Entry<String, Integer> e : goods.entrySet()) goodsTotal.merge(e.getKey(), e.getValue(), Integer::sum);
        if (oc) { storyPoints--; spPlanned++; }
        perShip.merge(sp.member.getId(), 1, Integer::sum);
        target.computeIfAbsent(sp.member.getId(), k -> new LinkedHashMap<>()).put(id, level + 1);
        buys.add(new Buy(sp.member, id, level + 1, c, goods, oc, gain[s][u]));
        return true;
    }

    String progress() {
        return "Planning upgrade levels (" + Math.min(cellsDone, cells) + " of " + cells + ")";
    }

    private void finish() {
        done = true;
        for (JAOFleetPlan.ShipPlan s : ships) {
            Map<String, Integer> t = target.get(s.member.getId());
            if (t == null || t.isEmpty()) continue;
            List<String> parts = new ArrayList<>();
            for (Map.Entry<String, Integer> e : t.entrySet()) parts.add(JAOEsr.upgradeName(e.getKey()) + " " + JAOEsr.level(s.member, e.getKey()) + " -> " + e.getValue());
            lines.add(s.name + ": " + String.join(", ", parts));
        }
        if (buys.isEmpty()) {
            if (ships.isEmpty()) note = "no ship of a ticked type to upgrade";
            else if (credits <= 0 && spent <= 0) note = "the credit limit has nothing left after the rest of the plan";
            else note = "no level worth its price (Minimum gain per upgrade level in the settings), or every allowed level is bought";
        }
        fleet.upgradePlan.putAll(target);
        Global.getLogger(JAOUpgrades.class).info("Auto Outfitting: upgrade levels planned: " + buys.size() + " for " + Math.round(spent) + " credits"
                + (goodsTotal.isEmpty() ? "" : " and " + goodsTotal) + (spPlanned > 0 ? " and " + spPlanned + " story points" : "") + ", order " + orderName(order)
                + (lines.isEmpty() ? (note == null ? "" : " (" + note + ")") : ": " + String.join("; ", lines)));
    }

    /** Levels this plan buys, for the panel. */
    int levels() { return buys.size(); }

    /** The commodities line for the panel ("12 Metals, 4 Heavy Machinery"), empty with none. */
    String goodsText() {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : goodsTotal.entrySet()) {
            String name = e.getKey();
            try { name = Global.getSettings().getCommoditySpec(e.getKey()).getName(); } catch (Throwable ignored) { }
            parts.add(e.getValue() + " " + name);
        }
        return String.join(", ", parts);
    }

    /**
     * Buys the planned levels (after the refit and the repairs), each one checked again: the ship is still in the fleet
     * and at the level the plan saw, the bill can be paid now, and an overclock level has a story point above the
     * reserve. Returns {levels bought, credits spent}.
     */
    float[] apply() {
        float bought = 0f, spentNow = 0f;
        if (buys.isEmpty()) return new float[]{0f, 0f};
        java.util.Set<String> inFleet = new java.util.HashSet<>();
        try {
            for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) inFleet.add(m.getId());
        } catch (Throwable t) {
            return new float[]{0f, 0f};
        }
        com.fs.starfarer.api.characters.MutableCharacterStatsAPI ps = Global.getSector().getPlayerStats();
        for (Buy b : buys) {
            try {
                if (!inFleet.contains(b.member.getId())) continue;
                int now = JAOEsr.level(b.member, b.id);
                if (now != b.level - 1) {
                    Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: " + b.member.getShipName() + "'s " + b.id + " is at level " + now + ", not " + (b.level - 1) + "; level " + b.level + " not bought");
                    continue;
                }
                if (b.overclock && ps.getStoryPoints() - 1 < JAOSettings.smodReserve) {
                    Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: no story point above the reserve for " + b.id + " level " + b.level + " on " + b.member.getShipName());
                    continue;
                }
                int p = JAOEsr.price(b.member, b.id, b.level, market);
                Object bill = JAOEsr.bill(b.id, p, materials);
                if (bill == null || !JAOEsr.canPay(bill, cargo, storage)) {
                    Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: can't pay for " + b.id + " level " + b.level + " on " + b.member.getShipName() + " any more");
                    continue;
                }
                float c0 = cargo.getCredits().get();
                float value = JAOEsr.buyLevel(b.member, b.id, bill, cargo, storage);
                if (value < 0f) continue;
                spentNow += c0 - cargo.getCredits().get();
                bought++;
                // ESR's bay charges the overclock point through the game's story option with no bonus XP
                if (b.overclock) ps.spendStoryPoints(1, true, null, true, 0f, "Overclocked " + JAOEsr.upgradeName(b.id) + " on " + JAOOfficers.shipName(b.member)
                        + " (" + b.member.getHullSpec().getNameWithDesignationWithDashClass() + ")");
            } catch (Throwable t) {
                Global.getLogger(JAOUpgrades.class).error("Auto Outfitting: couldn't buy " + b.id + " on " + b.member.getShipName(), t);
            }
        }
        Global.getLogger(JAOUpgrades.class).info("Auto Outfitting: upgrade levels bought: " + Math.round(bought) + " for " + Misc.getDGSCredits(spentNow));
        return new float[]{bought, spentNow};
    }

    /** ESR's hullmod again on every ship that got a level (after the refit screen saved its copy). */
    void resync() {
        for (Buy b : buys) JAOEsr.sync(b.member);
    }
}
