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
 * and for what ships in what order"; reworked in 0.5.115). "Buy upgrade levels" in the Optimize fleet panel, off by
 * default, shown with ESR.
 *  - Only at a friendly market with a spaceport (ESR's Extra Systems bay), like augments.
 *  - Credits: what the credit limit has left after shop items, s-mod changes and d-mod repairs. Prices are ESR's for this
 *    market (shipyard discount included).
 *  - "Pay with materials first": ESR's materials price is commodities only, worth 60% of the credit price, no credits.
 *    A level is paid that way while the goods are in cargo and storage here and fleet cargo keeps 30 days of supplies;
 *    otherwise in credits.
 *  - Ships: the planned ships whose type box is on, not locked or mothballed, in the order the setting picks: flagship
 *    first then biggest (default), biggest first, smallest first, flagship only, or best gain per credit across the
 *    fleet (gain share x deployment points per credit).
 *  - Warships: with "Upgrades to buy, in order" empty, the level whose gain in the ship's build score per credit is
 *    highest, and it has to add the minimum gain per 10,000 credits. With a list, only the listed upgrades, the first
 *    one first, up to the cap. Civilian ships: only their own list (logistics and cargo holds by default); the fleet
 *    upgrades add nothing a build score sees.
 *  - Caps: the highest level setting (0 = ESR's own maximum), one per hull size when set, levels per ship per run, ESR's
 *    own rules (appliesTo), and overclock levels past ESR's maximum only with the panel box on, one story point each
 *    from what the s-mod planner left above the reserve.
 *  - Scoring: a ship's base and each upgrade's next level are scored once; after a level is bought only that upgrade is
 *    scored again (the others keep their gain), and everything on the ship again after every third level.
 *  - Apply buys after the refit and the d-mod repairs, each level checked again against the ship's level and the bill.
 */
final class JAOUpgrades {
    /** Sector persistent data keys (per save). */
    static final String BUY = "jao_esrBuy", MATERIALS = "jao_esrMaterials", OVERCLOCK = "jao_esrOverclock";
    static final String TYPE_FRIGATES = "jao_esrFrigates", TYPE_DESTROYERS = "jao_esrDestroyers", TYPE_CRUISERS = "jao_esrCruisers",
            TYPE_CAPITALS = "jao_esrCapitals", TYPE_CIVILIAN = "jao_esrCivilian";
    /** Ship order settings (jao_esrOrder). */
    static final int FLAGSHIP_THEN_BIGGEST = 0, BIGGEST = 1, SMALLEST = 2, FLAGSHIP_ONLY = 3, BEST_GAIN = 4;
    /** Fleet cargo keeps this many days of supplies when levels are paid in materials. */
    static final float SUPPLY_DAYS = 30f;
    /** Every gain on a ship is scored again after this many levels bought on it. */
    static final int RESCORE_EVERY = 3;
    static final String SUPPLIES = "supplies";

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
        return cap(esrMax, overclock ? JAOEsr.overclockLevels() : 0, JAOSettings.esrMaxLevel, sizeCap(size));
    }

    /** The pure part of cap: ESR's maximum, the overclock levels allowed (0: none), the general setting and the hull size's (0: unset). */
    static int cap(int esrMax, int overclockLevels, int general, int bySize) {
        int top = esrMax + Math.max(0, overclockLevels);
        int c = bySize > 0 ? bySize : general > 0 ? general : top;
        return Math.max(0, Math.min(c, top));
    }

    private static int sizeCap(HullSize size) {
        if (size == null) return 0;
        switch (size) {
            case FRIGATE: return JAOSettings.esrMaxFrigate;
            case DESTROYER: return JAOSettings.esrMaxDestroyer;
            case CRUISER: return JAOSettings.esrMaxCruiser;
            case CAPITAL_SHIP: return JAOSettings.esrMaxCapital;
            default: return 0;
        }
    }

    static String orderName(int order) {
        switch (order) {
            case BIGGEST: return "biggest ships first";
            case SMALLEST: return "smallest ships first";
            case FLAGSHIP_ONLY: return "your flagship only";
            case BEST_GAIN: return "wherever a level adds the most per credit, fleet-wide";
            default: return "your flagship first, then the biggest ships";
        }
    }

    /**
     * How good a scored level is: its gain share per 10,000 credits, 0 when that is under the minimum or nothing.
     * Pure, for the checks.
     */
    static float per10k(float gain, float base, int price, float minGain) {
        if (gain <= 0f || base <= 0f || price <= 0) return 0f;
        float v = gain / base * 10000f / price;
        return v >= minGain ? v : 0f;
    }

    /** One planned level. */
    static final class Buy {
        final FleetMemberAPI member;
        final String id;
        /** The level bought (the ship's level + 1 at planning). */
        final int level;
        final int credits;
        final Map<String, Integer> goods;
        /** Paid with ESR's materials price (commodities, no credits). */
        final boolean materials;
        final boolean overclock;

        Buy(FleetMemberAPI member, String id, int level, int credits, Map<String, Integer> goods, boolean materials, boolean overclock) {
            this.member = member; this.id = id; this.level = level; this.credits = credits; this.goods = goods; this.materials = materials; this.overclock = overclock;
        }
    }

    final JAOFleetPlan fleet;
    final CargoAPI cargo, storage;
    final MarketAPI market;
    final boolean materials, overclock;
    final int order;
    final String[] ids;
    /** Ships in buying order, with each one's plan. */
    final List<JAOFleetPlan.ShipPlan> ships = new ArrayList<>();
    /** Credits the plan may still spend, and story points for overclock levels. */
    double credits;
    int storyPoints;
    /** Supplies fleet cargo keeps (SUPPLY_DAYS of the fleet's use). */
    final float supplyReserve;
    /** Commodities the plan takes (id -> units), and the part of them that comes out of fleet cargo. */
    final Map<String, Integer> goodsTotal = new TreeMap<>();
    private final Map<String, Integer> goodsCargo = new TreeMap<>();
    final List<Buy> buys = new ArrayList<>();
    /** Member id -> planned levels (only upgrades that change), for the model and the summary. */
    final Map<String, Map<String, Integer>> target = new LinkedHashMap<>();
    /** "Ship: Weapons 2 -> 4, Flux Grid 0 -> 1" lines. */
    final List<String> lines = new ArrayList<>();
    double spent;
    int spPlanned, scored;
    boolean done;
    /** Why nothing was bought (one line), when nothing was. */
    String note;

    // planning state
    private int shipIndex;
    private final Map<String, Integer> perShip = new LinkedHashMap<>();
    private final float[] base;
    private final boolean[] baseDone;
    /** Candidate gains per ship and upgrade (NaN: not looked at yet, negative: not a candidate). */
    private final float[][] gain;
    private final int[][] price;

    JAOUpgrades(JAOFleetPlan fleet, CargoAPI cargo, CargoAPI storage, MarketAPI market, double credits, int storyPoints) {
        this.fleet = fleet;
        this.cargo = cargo;
        this.storage = storage;
        this.market = market;
        this.materials = materials();
        this.overclock = overclock();
        this.order = JAOSettings.esrOrder;
        this.ids = JAOEsr.upgradeIds();
        this.credits = Math.max(0, credits);
        this.storyPoints = overclock ? Math.max(0, storyPoints) : 0;
        float reserve = 0f;
        try { reserve = Global.getSector().getPlayerFleet().getLogistics().getTotalSuppliesPerDay() * SUPPLY_DAYS; } catch (Throwable ignored) { }
        this.supplyReserve = Math.max(0f, reserve);
        List<JAOFleetPlan.ShipPlan> all = new ArrayList<>();
        for (JAOFleetPlan.ShipPlan s : fleet.ships) {
            FleetMemberAPI m = s.member;
            // a ship kept as it is (the refit screen's ship on its stock loadout, a no_autofit hull) still takes levels:
            // they don't touch its loadout. A locked ship is left out of everything.
            if (s.locked || m == null || m.isFighterWing() || m.isMothballed()) continue;
            if (!typeOn(m.getHullSpec().getHullSize(), s.civilian)) continue;
            if (order == FLAGSHIP_ONLY && !m.isFlagship()) continue;
            if (pickFor(s).length == 0 && s.civilian) continue;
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
        int n = ships.size(), u = ids.length;
        base = new float[n];
        baseDone = new boolean[n];
        gain = new float[n][u];
        price = new int[n][u];
        for (float[] g : gain) Arrays.fill(g, Float.NaN);
        done = n == 0 || u == 0 || (this.credits <= 0 && !materials);
        if (done) finish();
    }

    /** The fixed list for this ship: the civilian list for a civilian plan, else "Upgrades to buy, in order" (empty: by gain). */
    private static String[] pickFor(JAOFleetPlan.ShipPlan s) {
        return s.civilian ? JAOSettings.esrCivilianPick : JAOSettings.esrPick;
    }

    /** The level the plan gives this upgrade on this ship (its own level plus the planned ones). */
    private int plannedLevel(JAOFleetPlan.ShipPlan s, String id) {
        Map<String, Integer> t = target.get(s.member.getId());
        return t != null && t.containsKey(id) ? t.get(id) : JAOEsr.level(s.member, id);
    }

    /**
     * Every upgrade's level on this ship under the plan (its own levels and the planned ones), for the build score:
     * the model applies them all under ESR's modifier id, whether or not ESR's hullmod found the ship on the test stats.
     */
    private Map<String, Integer> levels(JAOFleetPlan.ShipPlan s) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String id : ids) {
            int l = plannedLevel(s, id);
            if (l > 0) m.put(id, l);
        }
        return m;
    }

    /** Plans for about budgetMs; true when done. */
    boolean step(long budgetMs) {
        if (done) return true;
        long end = System.nanoTime() + budgetMs * 1_000_000L;
        boolean exhausted = false;
        while (true) {
            if (credits <= 0 && !materials) { exhausted = true; break; }
            if (System.nanoTime() >= end) break;
            if (order == BEST_GAIN) {
                // every ship's candidates first, then the best level fleet-wide
                int s = nextUnscored();
                if (s >= 0) { score(s); continue; }
                int bs = -1, bu = -1;
                float best = 0f;
                for (int i = 0; i < ships.size(); i++) for (int u = 0; u < ids.length; u++) {
                    float r = ratio(i, u);
                    if (r > best) { best = r; bs = i; bu = u; }
                }
                if (bs < 0) { exhausted = true; break; }
                if (!take(bs, bu)) gain[bs][bu] = -1f;
            } else {
                if (shipIndex >= ships.size()) { exhausted = true; break; }
                int s = shipIndex;
                if (hasUnscored(s)) { score(s); continue; }
                int bu = -1;
                float best = 0f;
                for (int u = 0; u < ids.length; u++) {
                    float r = ratio(s, u);
                    if (r > best) { best = r; bu = u; }
                }
                if (bu < 0) { shipIndex++; continue; }
                if (!take(s, bu)) gain[s][bu] = -1f;
            }
        }
        if (!exhausted) return false;
        finish();
        return true;
    }

    private int nextUnscored() {
        for (int i = 0; i < ships.size(); i++) if (hasUnscored(i)) return i;
        return -1;
    }

    private boolean hasUnscored(int s) {
        for (float g : gain[s]) if (Float.isNaN(g)) return true;
        return false;
    }

    /**
     * Looks at ship s's open cells: the ones that can't be bought are closed for free, and at most one build score is
     * worked out per call (the ship's base, or one upgrade's next level).
     */
    private void score(int s) {
        JAOFleetPlan.ShipPlan sp = ships.get(s);
        try {
            String[] pick = pickFor(sp);
            boolean fixed = pick.length > 0;
            int cap = cap(sp.member.getHullSpec().getHullSize(), overclock);
            int perRun = JAOSettings.esrPerShip;
            boolean full = perRun > 0 && perShip.getOrDefault(sp.member.getId(), 0) >= perRun;
            for (int u = 0; u < ids.length; u++) {
                if (!Float.isNaN(gain[s][u])) continue;
                String id = ids[u];
                int level = plannedLevel(sp, id);
                boolean allowed = fixed ? Arrays.asList(pick).contains(id) : !Arrays.asList(JAOSettings.esrSkip).contains(id) && JAOEsr.combatUpgrade(id);
                if (full || !allowed || level >= cap || (level >= JAOEsr.maxLevel() && storyPoints <= 0) || !JAOEsr.upgradeApplies(sp.member, id)) {
                    gain[s][u] = -1f;
                    continue;
                }
                int p = JAOEsr.price(sp.member, id, level + 1, market);
                price[s][u] = p;
                // credits only go down while planning: a level they can't pay now stays out (materials are checked when it's taken)
                if (p == Integer.MAX_VALUE || p <= 0 || (!materials && p > credits + 0.5)) { gain[s][u] = -1f; continue; }
                if (fixed) { gain[s][u] = 0f; continue; }
                Map<String, Integer> have = levels(sp);
                if (!baseDone[s]) {
                    base[s] = fleet.scoreWithUpgrades(sp, have);
                    baseDone[s] = true;
                    scored++;
                    return;
                }
                Map<String, Integer> with = new LinkedHashMap<>(have);
                with.put(id, level + 1);
                gain[s][u] = Math.max(0f, fleet.scoreWithUpgrades(sp, with) - base[s]);
                scored++;
                return;
            }
        } catch (Throwable t) {
            Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: upgrade planning couldn't score " + sp.name, t);
            Arrays.fill(gain[s], -1f);
        }
    }

    /**
     * How good the next level of upgrade u on ship s is (0: not taken). A scored level: its gain share per 10,000
     * credits when that reaches the minimum, times the ship's deployment points in the fleet-wide order. A listed level:
     * a small value by list position (first listed first), under any scored one.
     */
    private float ratio(int s, int u) {
        float g = gain[s][u];
        if (Float.isNaN(g) || g < 0f) return 0f;
        JAOFleetPlan.ShipPlan sp = ships.get(s);
        int perRun = JAOSettings.esrPerShip;
        if (perRun > 0 && perShip.getOrDefault(sp.member.getId(), 0) >= perRun) return 0f;
        int p = price[s][u];
        if (!materials && p > credits + 0.5) return 0f;
        if (plannedLevel(sp, ids[u]) >= JAOEsr.maxLevel() && storyPoints <= 0) return 0f;
        String[] pick = pickFor(sp);
        if (pick.length > 0) return (1000 - Math.min(999, Arrays.asList(pick).indexOf(ids[u]))) * 1e-9f;
        float v = per10k(g, base[s], p, JAOSettings.esrMinGain);
        return order == BEST_GAIN ? v * Math.max(1f, sp.member.getDeploymentPointsCost()) : v;
    }

    /** Units of a commodity a cargo holds (0 for none). */
    private static int units(CargoAPI c, String id) {
        if (c == null) return 0;
        try { return (int) Math.floor(c.getCommodityQuantity(id) + 0.001f); } catch (Throwable t) { return 0; }
    }

    /**
     * Whether the plan can still pay this bill: its credits out of the credits left, its goods out of cargo then storage
     * (ESR's order) beyond what earlier levels take, and fleet cargo keeps its supply reserve. fromCargo gets the units
     * that come out of fleet cargo.
     */
    private boolean payable(Object bill, Map<String, Integer> fromCargo) {
        int c = JAOEsr.billCredits(bill);
        if (c == Integer.MAX_VALUE || c > credits + 0.5) return false;
        for (Map.Entry<String, Integer> e : JAOEsr.billGoods(bill).entrySet()) {
            String id = e.getKey();
            int need = e.getValue();
            int inCargo = Math.max(0, units(cargo, id) - goodsCargo.getOrDefault(id, 0));
            int inStorage = Math.max(0, units(storage, id) - (goodsTotal.getOrDefault(id, 0) - goodsCargo.getOrDefault(id, 0)));
            int take = Math.min(need, inCargo);
            if (need - take > inStorage) return false;
            if (SUPPLIES.equals(id) && take > 0 && inCargo - take < supplyReserve) return false;
            fromCargo.put(id, take);
        }
        return true;
    }

    /** Plans the next level of upgrade u on ship s; false when no bill for it can be paid from what's left. */
    private boolean take(int s, int u) {
        JAOFleetPlan.ShipPlan sp = ships.get(s);
        String id = ids[u];
        int level = plannedLevel(sp, id);
        boolean oc = level >= JAOEsr.maxLevel();
        if (oc && storyPoints <= 0) return false;
        int p = price[s][u];
        Object bill = null;
        boolean withMaterials = false;
        Map<String, Integer> fromCargo = new TreeMap<>();
        if (materials) {
            Object mb = JAOEsr.bill(id, p, true);
            // ESR hands back a credits bill when the upgrade has no materials: only a bill with goods counts here
            if (mb != null && !JAOEsr.billGoods(mb).isEmpty() && payable(mb, fromCargo)) { bill = mb; withMaterials = true; }
        }
        if (bill == null) {
            fromCargo.clear();
            Object cb = JAOEsr.bill(id, p, false);
            if (cb == null || !payable(cb, fromCargo)) return false;
            bill = cb;
        }
        int c = JAOEsr.billCredits(bill);
        Map<String, Integer> goods = new TreeMap<>(JAOEsr.billGoods(bill));
        credits -= c;
        spent += c;
        for (Map.Entry<String, Integer> e : goods.entrySet()) goodsTotal.merge(e.getKey(), e.getValue(), Integer::sum);
        for (Map.Entry<String, Integer> e : fromCargo.entrySet()) goodsCargo.merge(e.getKey(), e.getValue(), Integer::sum);
        if (oc) { storyPoints--; spPlanned++; }
        int n = perShip.merge(sp.member.getId(), 1, Integer::sum);
        target.computeIfAbsent(sp.member.getId(), k -> new LinkedHashMap<>()).put(id, level + 1);
        buys.add(new Buy(sp.member, id, level + 1, c, goods, withMaterials, oc));
        // the ship's new base is the score with this level; this upgrade's next level is looked at again, and every
        // gain on the ship after each RESCORE_EVERY levels
        if (pickFor(sp).length == 0) base[s] += Math.max(0f, gain[s][u]);
        gain[s][u] = Float.NaN;
        if (n % RESCORE_EVERY == 0) {
            Arrays.fill(gain[s], Float.NaN);
            baseDone[s] = false;
        }
        return true;
    }

    String progress() {
        String at = order != BEST_GAIN && shipIndex < ships.size() ? ", " + ships.get(shipIndex).name : "";
        return "Planning upgrade levels (" + buys.size() + " so far" + at + ")";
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
            else if (credits <= 0 && !materials) note = "the credit limit has nothing left after the rest of the plan";
            else note = "no level worth its price that the credit limit can still pay, or every allowed level is bought";
        }
        Global.getLogger(JAOUpgrades.class).info("Auto Outfitting: upgrade levels planned: " + buys.size() + " for " + Math.round(spent) + " credits"
                + (goodsTotal.isEmpty() ? "" : " and " + goodsTotal) + (spPlanned > 0 ? " and " + spPlanned + " story points" : "") + ", order " + orderName(order)
                + ", " + ships.size() + " ships, " + scored + " build scores"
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
     * and at the level the plan saw, the bill (the kind the plan chose) can be paid now, a materials bill leaves fleet
     * cargo its supply reserve, and an overclock level has a story point above the reserve. A level that fails a check
     * is not bought. Returns {levels bought, credits spent}.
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
                Object bill = JAOEsr.bill(b.id, p, b.materials);
                if (bill == null || !JAOEsr.canPay(bill, cargo, storage)) {
                    Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: can't pay for " + b.id + " level " + b.level + " on " + b.member.getShipName() + " any more");
                    continue;
                }
                Integer supplies = JAOEsr.billGoods(bill).get(SUPPLIES);
                if (supplies != null && supplies > 0) {
                    int inCargo = units(cargo, SUPPLIES), take = Math.min(supplies, inCargo);
                    if (take > 0 && inCargo - take < supplyReserve) {
                        Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: " + b.id + " level " + b.level + " on " + b.member.getShipName() + " would take fleet cargo under " + Math.round(supplyReserve) + " supplies; not bought");
                        continue;
                    }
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
        Global.getLogger(JAOUpgrades.class).info("Auto Outfitting: upgrade levels bought: " + Math.round(bought) + " of " + buys.size() + " for " + Misc.getDGSCredits(spentNow));
        return new float[]{bought, spentNow};
    }

    /** ESR's hullmod again on every ship that got a level (after the refit screen saved its copy). */
    void resync() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Buy b : buys) if (seen.add(b.member.getId())) JAOEsr.sync(b.member);
    }
}
