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
 * and for what ships in what order"; reworked in 0.5.115; 0.5.116, user 12/09: "needs weights for what is good for each
 * hull", "increasing the hull quality needs to also be factored"). "Buy upgrade levels" in the Optimize fleet panel, off
 * by default, shown with ESR.
 *  - Only at a friendly market with a spaceport (ESR's Extra Systems bay), like augments.
 *  - Credits: what the credit limit has left after shop items, s-mod changes and d-mod repairs. Prices are ESR's for this
 *    market (shipyard discount included).
 *  - "Pay with materials first": ESR's materials price is commodities only, worth 60% of the credit price, no credits.
 *    A level is paid that way while the goods are in cargo and storage here and fleet cargo keeps 30 days of supplies;
 *    otherwise in credits.
 *  - Ships: the planned ships whose type box is on, not locked or mothballed, in the order the setting picks: flagship
 *    first then biggest (default), biggest first, smallest first, flagship only, or best gain per credit across the
 *    fleet (gain share x deployment points per credit).
 *  - Warships: with "Upgrades for warships, in order" empty, the level whose gain in the ship's build score per credit
 *    is highest, and it has to add the minimum gain per 10,000 credits. The build score is the hull's own (its role, its
 *    planned fit); the gain is then multiplied by the upgrade's weight for the hull's role (the role's list, else the
 *    all-warships list, else 1; 0: never), times the hull size's list entry (0.5.125; cruisers logistics and
 *    conditioning 1, capitals 1.5). A fleet upgrade (logistics, holds, sensors, conditioning) is scored on a
 *    warship only when a weight list names it; logistics and conditioning then add their fleet worth (fleetShare). With a pick list, only the listed upgrades, the first one first, up to
 *    the cap. Civilian ships: only their own list (logistics, cargo holds and sensors by default), a level at a time
 *    on whichever listed upgrade is lowest.
 *  - Hull quality (the "quality" id; "Improve hull quality" in the panel, on by default): ESR's multiplier on every
 *    level. One step (the market's shipyard step, up to ESR's cap or the setting) is a candidate like a level: its gain
 *    is the build score with every planned level at the next quality. Needs Heavy Industry or Orbital Works here.
 *  - Caps: the highest level setting (0 = ESR's own maximum), one per hull size when set, levels per ship per run, ESR's
 *    own rules (appliesTo), and overclock levels past ESR's maximum only with the panel box on, one story point each
 *    from what the s-mod planner left above the reserve.
 *  - Scoring: a ship's base and each candidate are scored once; after a level is bought only that upgrade is scored
 *    again, the quality step's gain grows by the level's gain x step / quality, and after a quality step the other
 *    gains grow by the quality ratio; everything on the ship is scored again after every third purchase.
 *  - "Max out the rest" (0.5.126, on by default): once no level is worth its price, what the credit limit has left buys
 *    every other level ESR allows (fillTier): warship combat levels and quality steps first, then fleet upgrades on
 *    every ship, then a civilian ship's combat levels, the cheapest level first in each. No overclock levels.
 *  - Apply buys after the refit and the d-mod repairs, each purchase checked again against the ship and the bill.
 */
final class JAOUpgrades {
    /** Sector persistent data keys (per save). */
    static final String BUY = "jao_esrBuy", MATERIALS = "jao_esrMaterials", OVERCLOCK = "jao_esrOverclock", QUALITY_ON = "jao_esrQuality", FILL = "jao_esrFill";
    static final String TYPE_FRIGATES = "jao_esrFrigates", TYPE_DESTROYERS = "jao_esrDestroyers", TYPE_CRUISERS = "jao_esrCruisers",
            TYPE_CAPITALS = "jao_esrCapitals", TYPE_CIVILIAN = "jao_esrCivilian";
    /** Ship order settings (jao_esrOrder). */
    static final int FLAGSHIP_THEN_BIGGEST = 0, BIGGEST = 1, SMALLEST = 2, FLAGSHIP_ONLY = 3, BEST_GAIN = 4;
    /** Fleet cargo keeps this many days of supplies when purchases are paid in materials. */
    static final float SUPPLY_DAYS = 30f;
    /** Every gain on a ship is scored again after this many purchases on it. */
    static final int RESCORE_EVERY = 3;
    static final String SUPPLIES = "supplies";
    static final String QUALITY = JAOEsr.QUALITY;

    static boolean buy() { return flag(BUY, false); }
    static boolean materials() { return flag(MATERIALS, false); }
    static boolean overclock() { return flag(OVERCLOCK, false); }
    static boolean qualityOn() { return flag(QUALITY_ON, true); }
    /** 0.5.126: "Max out the rest" (on until the player turns it off). */
    static boolean fill() { return flag(FILL, true); }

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

    /** The hull quality cap: ESR's, or the setting in percent when it is set and lower. Pure. */
    static float qualityCap(float esrCap, int settingPct) {
        return settingPct > 0 ? Math.min(esrCap, settingPct / 100f) : esrCap;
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

    /** "weapons=1.5, engines=0.5" as id -> weight (0 to 10); entries that don't read as id=number are left out. Pure. */
    static Map<String, Float> parseWeights(String s) {
        Map<String, Float> out = new LinkedHashMap<>();
        if (s == null) return out;
        for (String part : s.toLowerCase().split(",")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String id = part.substring(0, eq).trim();
            try {
                float w = Float.parseFloat(part.substring(eq + 1).trim());
                if (!id.isEmpty() && !Float.isNaN(w)) out.put(id, Math.max(0f, Math.min(10f, w)));
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    /** The weight of an upgrade on a hull: its role's list, else the all-warships list, else 1. Pure. */
    static float weight(String id, Map<String, Float> all, Map<String, Float> role) {
        if (role != null && role.containsKey(id)) return role.get(id);
        if (all != null && all.containsKey(id)) return all.get(id);
        return 1f;
    }

    /** The settings key of a role's weight list: jao_esrWeightsBattleCarrier for BATTLE_CARRIER. */
    static String weightKey(JAORole r) {
        StringBuilder b = new StringBuilder("jao_esrWeights");
        for (String w : r.name().toLowerCase().split("_")) if (!w.isEmpty()) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }

    /**
     * A role's weights until the player sets them: a nudge toward what the role is for, on top of the build score
     * (which already scores the hull by its role). Conditioning is a fleet upgrade, so naming it lets skirmishers score
     * its peak performance time.
     */
    static String defaultWeights(JAORole r) {
        switch (r) {
            case SKIRMISHER: return "engines=1.25, conditioning=1";
            case FLANKER: return "engines=1.25";
            case CARRIER: return "hangars=1.5";
            case BATTLE_CARRIER: return "hangars=1.25";
            case PHASE: return "defenses=1.25, systems=1.25";
            case MISSILE_BOAT: return "magazines=1.25";
            case ANCHOR: case BRAWLER: return "durability=1.25";
            default: return "";
        }
    }

    /** The weight with the hull size's list on top: the role or all-warships weight times the size's entry (left out: 1). Pure. */
    static float weight(String id, Map<String, Float> all, Map<String, Float> role, Map<String, Float> size) {
        float w = weight(id, all, role);
        return size != null && size.containsKey(id) ? w * size.get(id) : w;
    }

    /** The settings key of a hull size's weight list (null for a size without one). */
    static String sizeWeightKey(HullSize size) {
        if (size == null) return null;
        switch (size) {
            case FRIGATE: return "jao_esrWeightsFrigates";
            case DESTROYER: return "jao_esrWeightsDestroyers";
            case CRUISER: return "jao_esrWeightsCruisers";
            case CAPITAL_SHIP: return "jao_esrWeightsCapitals";
            default: return null;
        }
    }

    /**
     * A hull size's weights until the player sets them (0.5.125, user 12/11: logistics for fleet upkeep and conditioning
     * for readiness spent per fight matter on capitals and cruisers). Naming a fleet upgrade here makes it a candidate on
     * that size.
     */
    static String defaultSizeWeights(HullSize size) {
        if (size == HullSize.CRUISER) return "logistics=1, conditioning=1";
        if (size == HullSize.CAPITAL_SHIP) return "logistics=1.5, conditioning=1.5";
        return "";
    }

    /**
     * What a fleet upgrade at full power is worth on a warship, as a share of the ship's build score (0.5.125). The build
     * score sees none of logistics (supply use, fuel use and supplies to recover -40%, crew -30% at full power) and only
     * the combat side of conditioning (peak time, CR loss past it, CR per deployment), so its recovery side (CR per
     * deployment -30%, daily CR recovery and hull repair +50%) is counted here. Holds and sensors: nothing.
     */
    static float fleetShare(String id) {
        if ("logistics".equals(id)) return 0.10f;
        if ("conditioning".equals(id)) return 0.08f;
        return 0f;
    }

    /** The fleet worth of these levels as a share of the build score: each level's fleet share times its power. Pure. */
    static float fleetValue(Map<String, Integer> levels, java.util.function.IntToDoubleFunction power) {
        float v = 0f;
        if (levels == null) return v;
        for (Map.Entry<String, Integer> e : levels.entrySet()) {
            float share = fleetShare(e.getKey());
            if (share > 0f && e.getValue() != null && e.getValue() > 0) v += share * (float) power.applyAsDouble(e.getValue());
        }
        return v;
    }

    /**
     * The max-out phase (0.5.126, user 12/11: "Sensors on all ships is fine after combat is done on all ships, same with
     * the rest", "once everything important is maxxed on the ships we care about, then just max the rest of the
     * upgrades"). Once no level is worth its price, what the credit limit has left buys every other level ESR allows,
     * in tiers, the cheapest level first inside a tier:
     *  0: a warship's combat levels and hull quality steps (the ones under the minimum gain);
     *  1: fleet upgrades on every ship (logistics, cargo holds, sensors, conditioning) and a civilian ship's quality;
     *  2: a civilian ship's combat levels.
     * -1: never: conditioning on a civilian ship (user 12/11: "Logitics ships actually don't need conditioning at all").
     * No overclock levels (no story points), and the skip list, a weight of 0, the level caps and the per-ship limit
     * all hold. Pure.
     */
    static int fillTier(boolean civilian, boolean combat, boolean quality, String id) {
        if (!civilian) return combat || quality ? 0 : 1;
        if ("conditioning".equals(id)) return -1;
        return combat ? 2 : 1;
    }

    /** Whether max-out purchase A goes before B: the lower tier, then the lower price. Pure. */
    static boolean fillBefore(int tierA, int priceA, int tierB, int priceB) {
        return tierA < tierB || (tierA == tierB && priceA < priceB);
    }

    static String pct(float quality) { return Math.round(quality * 100f) + "%"; }

    /** One planned purchase: an upgrade level, or a hull quality step (id QUALITY, level 0). */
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
        /** A quality step: the hull quality before and after. */
        final float qFrom, qTo;

        Buy(FleetMemberAPI member, String id, int level, int credits, Map<String, Integer> goods, boolean materials, boolean overclock, float qFrom, float qTo) {
            this.member = member; this.id = id; this.level = level; this.credits = credits; this.goods = goods; this.materials = materials; this.overclock = overclock;
            this.qFrom = qFrom; this.qTo = qTo;
        }

        boolean quality() { return QUALITY.equals(id); }
    }

    final JAOFleetPlan fleet;
    final CargoAPI cargo, storage;
    final MarketAPI market;
    final boolean materials, overclock, fill;
    final int order;
    /** ESR's upgrade ids, then QUALITY when quality steps can be bought here. */
    final String[] ids;
    /** The index of the quality cell in ids (-1: no quality steps). */
    final int qCell;
    final float qStep, qCap;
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
    /** "Ship (Role): Weapons 2 -> 4, Flux Grid 0 -> 1, hull quality 100% -> 110%" lines. */
    final List<String> lines = new ArrayList<>();
    double spent;
    int spPlanned, scored, qualitySteps;
    /** The max-out phase's share of the plan: levels, quality steps and credits. */
    int fillLevels, fillSteps;
    double fillSpent;
    boolean done;
    /** Why nothing was bought (one line), when nothing was. */
    String note;

    // planning state
    private int shipIndex;
    private final Map<String, Integer> perShip = new LinkedHashMap<>();
    private final float[] base;
    private final boolean[] baseDone;
    /** Candidate gains per ship and cell (NaN: not looked at yet, negative: not a candidate). */
    private final float[][] gain;
    private final int[][] price;
    /** Weights per ship and cell (the ship's role), and whether a weight list names the cell. */
    private final float[][] weight;
    private final boolean[][] named;
    private final JAORole[] role;
    /** Hull quality per ship: now, and under the plan. */
    private final float[] q0, q;
    private final int[] bought;
    /** The max-out phase: on once the scored levels are done, and each cell's tier (FILL_UNKNOWN: not looked at, -1: closed). */
    private boolean filling;
    private int[][] fillTiers;
    private static final int FILL_UNKNOWN = Integer.MIN_VALUE;

    JAOUpgrades(JAOFleetPlan fleet, CargoAPI cargo, CargoAPI storage, MarketAPI market, double credits, int storyPoints) {
        this.fleet = fleet;
        this.cargo = cargo;
        this.storage = storage;
        this.market = market;
        this.materials = materials();
        this.overclock = overclock();
        this.fill = fill();
        this.order = JAOSettings.esrOrder;
        float step = 0f, cap = 0f;
        if (qualityOn() && JAOEsr.qualityBuys()) {
            step = JAOEsr.qualityStep(market);
            cap = qualityCap(JAOEsr.qualityCap(), JAOSettings.esrQualityMax);
        }
        this.qStep = step;
        this.qCap = cap;
        String[] up = JAOEsr.upgradeIds();
        if (step > 0f && cap > 0f && up.length > 0) {
            ids = Arrays.copyOf(up, up.length + 1);
            ids[up.length] = QUALITY;
            qCell = up.length;
        } else {
            ids = up;
            qCell = -1;
        }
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
            if (s.locked || s.hired || m == null || m.isFighterWing() || m.isMothballed()) continue;
            if (!typeOn(m.getHullSpec().getHullSize(), s.support())) continue;
            if (order == FLAGSHIP_ONLY && !m.isFlagship()) continue;
            if (pickFor(s).length == 0 && s.support() && !fill) continue;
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
        weight = new float[n][u];
        named = new boolean[n][u];
        role = new JAORole[n];
        q0 = new float[n];
        q = new float[n];
        bought = new int[n];
        for (int i = 0; i < n; i++) {
            Arrays.fill(gain[i], Float.NaN);
            JAOFleetPlan.ShipPlan s = ships.get(i);
            try { role[i] = s.support() ? JAORole.CIVILIAN : JAOOptimizer.roleOf(s.member.getHullSpec()); } catch (Throwable t) { role[i] = null; }
            Map<String, Float> rw = role[i] == null ? null : JAOSettings.esrRoleWeights.get(role[i]);
            Map<String, Float> sw = s.support() ? null : JAOSettings.esrSizeWeights.get(s.member.getHullSpec().getHullSize());
            for (int c = 0; c < u; c++) {
                weight[i][c] = weight(ids[c], JAOSettings.esrWeights, rw, sw);
                named[i][c] = JAOSettings.esrWeights.containsKey(ids[c]) || (rw != null && rw.containsKey(ids[c])) || (sw != null && sw.containsKey(ids[c]));
            }
            q0[i] = q[i] = qCell >= 0 ? JAOEsr.quality(s.member) : 0f;
        }
        done = n == 0 || u == 0 || (this.credits <= 0 && !materials);
        if (done) finish();
    }

    /** The fixed list for this ship: the civilian list for a civilian plan, else "Upgrades for warships, in order" (empty: by gain). */
    private static String[] pickFor(JAOFleetPlan.ShipPlan s) {
        return s.support() ? JAOSettings.esrCivilianPick : JAOSettings.esrPick;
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
            if (QUALITY.equals(id)) continue;
            int l = plannedLevel(s, id);
            if (l > 0) m.put(id, l);
        }
        return m;
    }

    /** The quality a step takes ship s to. */
    private float nextQuality(int s) { return Math.min(qCap, q[s] + qStep); }

    /** Plans for about budgetMs; true when done. */
    boolean step(long budgetMs) {
        if (done) return true;
        long end = System.nanoTime() + budgetMs * 1_000_000L;
        boolean exhausted = false;
        while (true) {
            if (credits <= 0 && !materials) { exhausted = true; break; }
            if (System.nanoTime() >= end) break;
            if (filling) {
                int[] c = fillNext();
                if (c == null) { exhausted = true; break; }
                double before = spent;
                if (take(c[0], c[1])) {
                    if (c[1] == qCell) fillSteps++; else fillLevels++;
                    fillSpent += spent - before;
                    fillTiers[c[0]][c[1]] = FILL_UNKNOWN;
                } else { fillTiers[c[0]][c[1]] = -1; unpaid = true; }
                continue;
            }
            if (order == BEST_GAIN) {
                // every ship's candidates first, then the best purchase fleet-wide
                int s = nextUnscored();
                if (s >= 0) { score(s); continue; }
                int bs = -1, bu = -1;
                float best = 0f;
                for (int i = 0; i < ships.size(); i++) for (int u = 0; u < ids.length; u++) {
                    float r = ratio(i, u);
                    if (r > best) { best = r; bs = i; bu = u; }
                }
                if (bs < 0) {
                    if (startFill()) continue;
                    exhausted = true;
                    break;
                }
                if (!take(bs, bu)) { gain[bs][bu] = -1f; unpaid = true; }
            } else {
                if (shipIndex >= ships.size()) {
                    if (startFill()) continue;
                    exhausted = true;
                    break;
                }
                int s = shipIndex;
                if (hasUnscored(s)) { score(s); continue; }
                int bu = -1;
                float best = 0f;
                for (int u = 0; u < ids.length; u++) {
                    float r = ratio(s, u);
                    if (r > best) { best = r; bu = u; }
                }
                if (bu < 0) { shipIndex++; continue; }
                if (!take(s, bu)) { gain[s][bu] = -1f; unpaid = true; }
            }
        }
        if (!exhausted) return false;
        finish();
        return true;
    }

    /** 0.5.128: the lowest price of a level the credits left couldn't pay (Integer.MAX_VALUE: none), and a purchase that couldn't be paid. */
    private int cheapestDear = Integer.MAX_VALUE;
    private boolean unpaid;

    /** 0.5.128: why a plan bought nothing (the log line and the panel named two reasons at once). */
    static String emptyNote(boolean fill, int cheapestDear, boolean unpaid) {
        if (cheapestDear < Integer.MAX_VALUE) return "the credit limit can't pay the next level, the cheapest one costs " + String.format(java.util.Locale.US, "%,d", cheapestDear) + " credits";
        if (unpaid) return "the next level couldn't be paid with the credits and materials here";
        return fill ? "every allowed level is bought" : "no level left is worth its price";
    }

    /** Starts the max-out phase when it is on; false when it is off. */
    private boolean startFill() {
        if (!fill) return false;
        filling = true;
        fillTiers = new int[ships.size()][ids.length];
        for (int[] row : fillTiers) Arrays.fill(row, FILL_UNKNOWN);
        return true;
    }

    /** The next max-out purchase {ship, cell}: the lowest tier, then the lowest price, then the ship order; null with none left. */
    private int[] fillNext() {
        int bs = -1, bu = -1;
        List<String> skip = Arrays.asList(JAOSettings.esrSkip);
        int perRun = JAOSettings.esrPerShip;
        for (int s = 0; s < ships.size(); s++) {
            JAOFleetPlan.ShipPlan sp = ships.get(s);
            if (perRun > 0 && perShip.getOrDefault(sp.member.getId(), 0) >= perRun) continue;
            for (int u = 0; u < ids.length; u++) {
                if (fillTiers[s][u] == FILL_UNKNOWN) fillCell(s, u, skip);
                int t = fillTiers[s][u];
                if (t < 0) continue;
                // credits only go down: a level they can't pay now stays out (materials are checked when it's taken)
                if (!materials && price[s][u] > credits + 0.5) { fillTiers[s][u] = -1; cheapestDear = Math.min(cheapestDear, price[s][u]); continue; }
                if (bs < 0 || fillBefore(t, price[s][u], fillTiers[bs][bu], price[bs][bu])) { bs = s; bu = u; }
            }
        }
        return bs < 0 ? null : new int[]{bs, bu};
    }

    /** Sets cell u on ship s for the max-out phase: its tier and the next level's price, or closed. */
    private void fillCell(int s, int u, List<String> skip) {
        JAOFleetPlan.ShipPlan sp = ships.get(s);
        String id = ids[u];
        boolean isQ = u == qCell;
        fillTiers[s][u] = -1;
        try {
            if (skip.contains(id) || (!sp.support() && weight[s][u] <= 0f)) return;
            int tier = fillTier(sp.support(), !isQ && JAOEsr.combatUpgrade(id), isQ, id);
            if (tier < 0) return;
            int p;
            if (isQ) {
                if (q[s] >= qCap - 1e-4f) return;
                p = JAOEsr.qualityPrice(sp.member, q[s], nextQuality(s), market);
            } else {
                int level = plannedLevel(sp, id);
                // no overclock levels here: the cap without them
                if (level >= cap(sp.member.getHullSpec().getHullSize(), false) || !JAOEsr.upgradeApplies(sp.member, id)) return;
                p = JAOEsr.price(sp.member, id, level + 1, market);
            }
            if (p == Integer.MAX_VALUE || p <= 0) return;
            price[s][u] = p;
            fillTiers[s][u] = tier;
        } catch (Throwable t) {
            Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: upgrade planning couldn't price " + id + " on " + sp.name, t);
        }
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
     * worked out per call (the ship's base, or one candidate).
     */
    private void score(int s) {
        JAOFleetPlan.ShipPlan sp = ships.get(s);
        try {
            String[] pick = pickFor(sp);
            boolean fixed = pick.length > 0;
            // a civilian ship with an empty list (planned only for the max-out phase) has no scored levels
            if (sp.support() && !fixed) { Arrays.fill(gain[s], -1f); return; }
            List<String> picked = Arrays.asList(pick), skip = Arrays.asList(JAOSettings.esrSkip);
            int cap = cap(sp.member.getHullSpec().getHullSize(), overclock);
            int perRun = JAOSettings.esrPerShip;
            boolean full = perRun > 0 && perShip.getOrDefault(sp.member.getId(), 0) >= perRun;
            for (int u = 0; u < ids.length; u++) {
                if (!Float.isNaN(gain[s][u])) continue;
                String id = ids[u];
                boolean isQ = u == qCell;
                // by gain: a weight above 0, not skipped, and a combat upgrade or one a weight list names
                boolean allowed = fixed ? picked.contains(id) : weight[s][u] > 0f && !skip.contains(id) && (isQ || named[s][u] || JAOEsr.combatUpgrade(id));
                int p;
                if (isQ) {
                    if (full || !allowed || q[s] >= qCap - 1e-4f) { gain[s][u] = -1f; continue; }
                    p = JAOEsr.qualityPrice(sp.member, q[s], nextQuality(s), market);
                } else {
                    int level = plannedLevel(sp, id);
                    if (full || !allowed || level >= cap || (level >= JAOEsr.maxLevel() && storyPoints <= 0) || !JAOEsr.upgradeApplies(sp.member, id)) {
                        gain[s][u] = -1f;
                        continue;
                    }
                    p = JAOEsr.price(sp.member, id, level + 1, market);
                }
                price[s][u] = p;
                // credits only go down while planning: a purchase they can't pay now stays out (materials are checked when it's taken)
                if (p == Integer.MAX_VALUE || p <= 0 || (!materials && p > credits + 0.5)) { gain[s][u] = -1f; continue; }
                if (fixed) { gain[s][u] = 0f; continue; }
                Map<String, Integer> have = levels(sp);
                // quality multiplies levels: with none on the ship a step adds nothing yet (take() raises it as levels come)
                if (isQ && have.isEmpty()) { gain[s][u] = 0f; continue; }
                if (!baseDone[s]) {
                    base[s] = fleet.scoreWithUpgrades(sp, have, q[s]);
                    baseDone[s] = true;
                    scored++;
                    // 0.5.141: no base score, nothing bought by gain for this ship (NaN marks a cell not looked at yet)
                    if (Float.isNaN(base[s]) || Float.isInfinite(base[s])) Arrays.fill(gain[s], -1f);
                    return;
                }
                float with, qNow = q[s] > 0f ? q[s] : JAOEsr.quality(sp.member), qWith = qNow;
                Map<String, Integer> next = have;
                if (isQ) {
                    qWith = nextQuality(s);
                    with = fleet.scoreWithUpgrades(sp, have, qWith);
                } else {
                    next = new LinkedHashMap<>(have);
                    next.put(id, plannedLevel(sp, id) + 1);
                    with = fleet.scoreWithUpgrades(sp, next, q[s]);
                }
                // 0.5.125: on a warship logistics and conditioning also count their fleet worth, which the build score leaves out
                float fleetGain = 0f;
                if (!sp.support()) {
                    final float qa = qNow, qb = qWith;
                    fleetGain = base[s] * (fleetValue(next, l -> JAOEsr.power(l, qb)) - fleetValue(have, l -> JAOEsr.power(l, qa)));
                }
                float g = Math.max(0f, with - base[s]) + Math.max(0f, fleetGain);
                gain[s][u] = Float.isNaN(g) || Float.isInfinite(g) ? -1f : g;
                scored++;
                return;
            }
        } catch (Throwable t) {
            Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: upgrade planning couldn't score " + sp.name, t);
            Arrays.fill(gain[s], -1f);
        }
    }

    /**
     * How good the next purchase in cell u on ship s is (0: not taken). A scored one: its weighted gain share per
     * 10,000 credits when that reaches the minimum, times the ship's deployment points in the fleet-wide order. A listed
     * one: a small value by list position (first listed first), under any scored one.
     */
    private float ratio(int s, int u) {
        float g = gain[s][u];
        if (Float.isNaN(g) || g < 0f) return 0f;
        JAOFleetPlan.ShipPlan sp = ships.get(s);
        int perRun = JAOSettings.esrPerShip;
        if (perRun > 0 && perShip.getOrDefault(sp.member.getId(), 0) >= perRun) return 0f;
        int p = price[s][u];
        if (!materials && p > credits + 0.5) { cheapestDear = Math.min(cheapestDear, p); return 0f; }
        if (u != qCell && plannedLevel(sp, ids[u]) >= JAOEsr.maxLevel() && storyPoints <= 0) return 0f;
        String[] pick = pickFor(sp);
        if (pick.length > 0) return listValue(Arrays.asList(pick).indexOf(ids[u]), u == qCell ? 0 : plannedLevel(sp, ids[u]), sp.support());
        float v = per10k(g * weight[s][u], base[s], p, JAOSettings.esrMinGain);
        return order == BEST_GAIN ? v * Math.max(1f, sp.member.getDeploymentPointsCost()) : v;
    }

    /**
     * How good the next level of a listed upgrade is: a small value under any scored one. A warship list: by list
     * position, so the first listed goes to its cap first. A civilian list (0.5.125): the lowest level first, then list
     * position, so the listed upgrades go up together (a level's price grows with the level). Pure.
     */
    static float listValue(int index, int level, boolean spread) {
        int rank = Math.max(0, index) + (spread ? 16 * Math.max(0, level) : 0);
        return (10000 - Math.min(9999, rank)) * 1e-9f;
    }

    /** Units of a commodity a cargo holds (0 for none). */
    private static int units(CargoAPI c, String id) {
        if (c == null) return 0;
        try { return (int) Math.floor(c.getCommodityQuantity(id) + 0.001f); } catch (Throwable t) { return 0; }
    }

    /**
     * Whether the plan can still pay this bill: its credits out of the credits left, its goods out of cargo then storage
     * (ESR's order) beyond what earlier purchases take, and fleet cargo keeps its supply reserve. fromCargo gets the units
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

    /** Plans the next purchase in cell u on ship s; false when no bill for it can be paid from what's left. */
    private boolean take(int s, int u) {
        JAOFleetPlan.ShipPlan sp = ships.get(s);
        String id = ids[u];
        boolean isQ = u == qCell;
        int level = isQ ? 0 : plannedLevel(sp, id);
        boolean oc = !isQ && level >= JAOEsr.maxLevel();
        if (oc && storyPoints <= 0) return false;
        int p = price[s][u];
        Object bill = null;
        boolean withMaterials = false;
        Map<String, Integer> fromCargo = new TreeMap<>();
        if (materials) {
            Object mb = isQ ? JAOEsr.qualityBill(p, true) : JAOEsr.bill(id, p, true);
            // ESR hands back a credits bill when there are no materials: only a bill with goods counts here
            if (mb != null && !JAOEsr.billGoods(mb).isEmpty() && payable(mb, fromCargo)) { bill = mb; withMaterials = true; }
        }
        if (bill == null) {
            fromCargo.clear();
            Object cb = isQ ? JAOEsr.qualityBill(p, false) : JAOEsr.bill(id, p, false);
            if (cb == null || !payable(cb, fromCargo)) return false;
            bill = cb;
        }
        int c = JAOEsr.billCredits(bill);
        Map<String, Integer> goods = new TreeMap<>(JAOEsr.billGoods(bill));
        credits -= c;
        spent += c;
        for (Map.Entry<String, Integer> e : goods.entrySet()) goodsTotal.merge(e.getKey(), e.getValue(), Integer::sum);
        for (Map.Entry<String, Integer> e : fromCargo.entrySet()) goodsCargo.merge(e.getKey(), e.getValue(), Integer::sum);
        boolean byGain = pickFor(sp).length == 0;
        float g = byGain ? Math.max(0f, gain[s][u]) : 0f;
        if (isQ) {
            float from = q[s], to = nextQuality(s);
            buys.add(new Buy(sp.member, id, 0, c, goods, withMaterials, false, from, to));
            qualitySteps++;
            q[s] = to;
            // every level on the ship is worth more by the quality ratio; the next step is scored again
            if (byGain && from > 0f) for (int i = 0; i < ids.length; i++) if (i != u && gain[s][i] > 0f) gain[s][i] *= to / from;
        } else {
            if (oc) { storyPoints--; spPlanned++; }
            perShip.merge(sp.member.getId(), 1, Integer::sum);
            target.computeIfAbsent(sp.member.getId(), k -> new LinkedHashMap<>()).put(id, level + 1);
            buys.add(new Buy(sp.member, id, level + 1, c, goods, withMaterials, oc, 0f, 0f));
            // a quality step is worth more by this level's gain x step / quality
            if (byGain && qCell >= 0 && gain[s][qCell] >= 0f && q[s] > 0f) gain[s][qCell] += g * (nextQuality(s) - q[s]) / q[s];
        }
        // the ship's new base is the score with this purchase; its cell is looked at again, and every gain on the ship
        // after each RESCORE_EVERY purchases
        base[s] += g;
        gain[s][u] = Float.NaN;
        if (++bought[s] % RESCORE_EVERY == 0) {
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
        for (int i = 0; i < ships.size(); i++) {
            JAOFleetPlan.ShipPlan s = ships.get(i);
            Map<String, Integer> t = target.get(s.member.getId());
            List<String> parts = new ArrayList<>();
            if (t != null) for (Map.Entry<String, Integer> e : t.entrySet()) parts.add(JAOEsr.upgradeName(e.getKey()) + " " + JAOEsr.level(s.member, e.getKey()) + " -> " + e.getValue());
            if (q[i] > q0[i] + 1e-4f) parts.add("hull quality " + pct(q0[i]) + " -> " + pct(q[i]));
            if (parts.isEmpty()) continue;
            lines.add(s.name + (role[i] == null || role[i] == JAORole.CIVILIAN ? "" : " (" + role[i].label + ")") + ": " + String.join(", ", parts));
        }
        if (buys.isEmpty()) {
            if (ships.isEmpty()) note = "no ship of a ticked type to upgrade";
            else if (credits <= 0 && !materials) note = "the credit limit has nothing left after the rest of the plan";
            else note = emptyNote(fill, cheapestDear, unpaid);
        }
        Global.getLogger(JAOUpgrades.class).info("Auto Outfitting: upgrade levels planned: " + levels() + (qualitySteps > 0 ? " and " + qualitySteps + " hull quality steps" : "")
                + " for " + Math.round(spent) + " credits"
                + (fill ? ", max-out phase " + fillLevels + " levels and " + fillSteps + " quality steps for " + Math.round(fillSpent) + " credits" : ", max-out phase off")
                + (goodsTotal.isEmpty() ? "" : " and " + goodsTotal) + (spPlanned > 0 ? " and " + spPlanned + " story points" : "") + ", order " + orderName(order)
                + ", quality " + (qCell >= 0 ? "step " + qStep + " up to " + qCap : "not bought here")
                + ", " + ships.size() + " ships, " + scored + " build scores"
                + (lines.isEmpty() ? (note == null ? "" : " (" + note + ")") : ": " + String.join("; ", lines)));
    }

    /** Levels this plan buys, for the panel (quality steps are counted apart). */
    int levels() { return buys.size() - qualitySteps; }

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
     * Buys the planned levels and quality steps (after the refit and the repairs), each one checked again: the ship is
     * still in the fleet and at the level or quality the plan saw, the bill (the kind the plan chose) can be paid now, a
     * materials bill leaves fleet cargo its supply reserve, and an overclock level has a story point above the reserve.
     * A purchase that fails a check is not made. 0.5.137 (log 12/15: 411 purchases took one frame of 2 s): one purchase a
     * call, and each ship is refreshed once, after all of them; before, every purchase recalculated the whole fleet.
     * ESR keeps levels and quality in its own data, so checks and prices don't need the refresh. True when all is done;
     * bought then holds {levels bought, credits spent, quality steps bought}.
     */
    boolean applyOne() {
        if (buys.isEmpty()) return true;
        if (inFleet == null) {
            inFleet = new java.util.HashSet<>();
            try {
                for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) inFleet.add(m.getId());
            } catch (Throwable t) {
                return true;
            }
        }
        if (applyAt < buys.size()) {
            buyOne(buys.get(applyAt++));
            return false;
        }
        if (!changed.isEmpty()) {
            java.util.Iterator<FleetMemberAPI> it = changed.iterator();
            FleetMemberAPI m = it.next();
            it.remove();
            JAOEsr.refresh(m);
            return false;
        }
        Global.getLogger(JAOUpgrades.class).info("Auto Outfitting: upgrade levels bought: " + Math.round(result[0]) + " of " + levels()
                + (qualitySteps > 0 ? ", hull quality steps: " + Math.round(result[2]) + " of " + qualitySteps : "") + " for " + Misc.getDGSCredits(result[1]));
        return true;
    }

    private java.util.Set<String> inFleet;
    private int applyAt;
    /** Ships with a purchase that still need their refresh. */
    private final java.util.Set<FleetMemberAPI> changed = new java.util.LinkedHashSet<>();
    /** {levels bought, credits spent, quality steps bought}. */
    final float[] result = new float[3];

    String applyProgress() { return "Buying upgrade levels (" + Math.min(applyAt + 1, buys.size()) + " of " + buys.size() + ")"; }

    private void buyOne(Buy b) {
        com.fs.starfarer.api.characters.MutableCharacterStatsAPI ps = Global.getSector().getPlayerStats();
        try {
            if (!inFleet.contains(b.member.getId())) return;
            String what = b.quality() ? "hull quality " + pct(b.qTo) : b.id + " level " + b.level;
            int p;
            Object bill;
            if (b.quality()) {
                float now = JAOEsr.quality(b.member);
                if (Math.abs(now - b.qFrom) > 0.002f) {
                    Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: " + b.member.getShipName() + "'s hull quality is " + now + ", not " + b.qFrom + "; " + what + " not bought");
                    return;
                }
                p = JAOEsr.qualityPrice(b.member, b.qFrom, b.qTo, market);
                bill = JAOEsr.qualityBill(p, b.materials);
            } else {
                int now = JAOEsr.level(b.member, b.id);
                if (now != b.level - 1) {
                    Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: " + b.member.getShipName() + "'s " + b.id + " is at level " + now + ", not " + (b.level - 1) + "; level " + b.level + " not bought");
                    return;
                }
                if (b.overclock && ps.getStoryPoints() - 1 < JAOSettings.smodReserve) {
                    Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: no story point above the reserve for " + what + " on " + b.member.getShipName());
                    return;
                }
                p = JAOEsr.price(b.member, b.id, b.level, market);
                bill = JAOEsr.bill(b.id, p, b.materials);
            }
            if (bill == null || !JAOEsr.canPay(bill, cargo, storage)) {
                Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: can't pay for " + what + " on " + b.member.getShipName() + " any more");
                return;
            }
            Integer supplies = JAOEsr.billGoods(bill).get(SUPPLIES);
            if (supplies != null && supplies > 0) {
                int inCargo = units(cargo, SUPPLIES), take = Math.min(supplies, inCargo);
                if (take > 0 && inCargo - take < supplyReserve) {
                    Global.getLogger(JAOUpgrades.class).warn("Auto Outfitting: " + what + " on " + b.member.getShipName() + " would take fleet cargo under " + Math.round(supplyReserve) + " supplies; not bought");
                    return;
                }
            }
            float c0 = cargo.getCredits().get();
            float value = b.quality() ? JAOEsr.buyQuality(b.member, b.qTo, bill, cargo, storage) : JAOEsr.buyLevel(b.member, b.id, bill, cargo, storage);
            if (value < 0f) return;
            changed.add(b.member);
            result[1] += c0 - cargo.getCredits().get();
            if (b.quality()) result[2]++; else result[0]++;
            // ESR's bay charges the overclock point through the game's story option with no bonus XP
            // 0.5.141: only for a level Extra System Reloaded took
            if (b.overclock && JAOEsr.recorded) ps.spendStoryPoints(1, true, null, true, 0f, "Overclocked " + JAOEsr.upgradeName(b.id) + " on " + JAOOfficers.shipName(b.member)
                    + " (" + b.member.getHullSpec().getNameWithDesignationWithDashClass() + ")");
        } catch (Throwable t) {
            Global.getLogger(JAOUpgrades.class).error("Auto Outfitting: couldn't buy " + b.id + " on " + b.member.getShipName(), t);
        }
    }

    /** ESR's hullmod again on every ship that got a level or a quality step (after the refit screen saved its copy). */
    void resync() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Buy b : buys) if (seen.add(b.member.getId())) JAOEsr.sync(b.member);
    }
}
