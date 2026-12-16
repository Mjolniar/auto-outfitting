package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.loading.HullModSpecAPI;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Random Assortment of Things hull alterations for Optimize fleet (0.5.135, user 12/15: "add support for RAT alterations
 * please"; "Place alterations" in the panel, per save, on by default, shown with RAT installed).
 *  - An alteration is a hullmod with the tag rat_alteration, installed from an item, one per ship, anywhere (RAT asks for
 *    no dock). Taking one off gives the item back.
 *  - Alterations that move: the items in fleet cargo, in this market's storage, and the ones on the plan's ships.
 *  - Left to the player: the ones jao_rules alteration_manual names (they change the crew or the captain, or need a skill
 *    picked). A ship with one of those, or with an alteration built into it, is left out.
 *  - Order: 1. civilian ships that hold the fleet's burn level down get the burn ones, when there are enough for all of the
 *    slowest. 2. warships: the share an alteration adds to the ship's build score, per deployment point, times the ship's
 *    deployment points. 3. what is left and saves supplies or fuel goes to the ships it saves the most on.
 *  - The plan fits every ship with its new alteration on (JAOFleetPlan.variantOf); Apply moves the items before the fits.
 */
final class JAOAlterations {
    static final String TAG = "rat_alteration", ITEM = "rat_alteration_install", VOID = "svc";
    /** Sector persistent data key of the "Place alterations" box (per save; on by default). */
    static final String PLACE = "jao_placeAlterations";
    /** An alteration already on a ship counts this much more there. */
    static final float STAY = 0.1f;
    /** The least share of a ship's build score an alteration must add. */
    static final float MIN_GAIN = 0.004f;
    /** Deployment point changes count this much while the warships all fit in one deployment, and in full beyond it. */
    static final float DP_SLACK = 0.25f;
    /** What a supply and a light year of one fuel are worth (credits a month; 40 light years a month). */
    static final float SUPPLY = 100f, FUEL = 25f * 40f;

    private static Boolean present;

    /** RAT is enabled and its alteration class is reachable (checked once). */
    static boolean present() {
        if (present == null) {
            boolean on = false;
            try {
                if (Global.getSettings().getModManager().isModEnabled(JAOProduction.RAT_ID)) {
                    JAORatAlter.probe();
                    on = true;
                }
            } catch (Throwable t) {
                Global.getLogger(JAOAlterations.class).warn("Auto Outfitting: Random Assortment of Things' alterations couldn't be read; they are left alone", t);
            }
            present = on;
        }
        return present;
    }

    static boolean place() {
        try { return !Boolean.FALSE.equals(Global.getSector().getPersistentData().get(PLACE)); } catch (Throwable t) { return true; }
    }

    static void setPlace(boolean on) {
        try { Global.getSector().getPersistentData().put(PLACE, on); } catch (Throwable ignored) { }
    }

    private static final Map<String, Boolean> IS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The hullmod is an alteration (RAT's tag). */
    static boolean alteration(String id) {
        if (id == null) return false;
        return IS.computeIfAbsent(id, k -> {
            try {
                HullModSpecAPI s = Global.getSettings().getHullModSpec(k);
                return s != null && s.hasTag(TAG);
            } catch (Throwable t) { return false; }
        });
    }

    /** The alteration on this loadout, or null. */
    static String on(ShipVariantAPI v) {
        for (String id : v.getHullMods()) if (alteration(id)) return id;
        return null;
    }

    static int count(CargoAPI c, String id) {
        if (c == null) return 0;
        try { return (int) Math.floor(c.getQuantity(CargoAPI.CargoItemType.SPECIAL, new SpecialItemData(ITEM, id)) + 0.001f); } catch (Throwable t) { return 0; }
    }

    private static boolean take(CargoAPI cargo, CargoAPI storage, String id) {
        SpecialItemData item = new SpecialItemData(ITEM, id);
        if (count(cargo, id) > 0) { cargo.removeItems(CargoAPI.CargoItemType.SPECIAL, item, 1f); return true; }
        if (count(storage, id) > 0) { storage.removeItems(CargoAPI.CargoItemType.SPECIAL, item, 1f); return true; }
        return false;
    }

    final JAOFleetPlan fleet;
    final CargoAPI cargo, storage;
    final MarketAPI market;
    /** Ships that take an alteration, the one each has now, and each ship's loadout without it. */
    final List<FleetMemberAPI> ships = new ArrayList<>();
    final List<Boolean> civilian = new ArrayList<>();
    final List<String> now = new ArrayList<>();
    private final List<ShipVariantAPI> bare = new ArrayList<>();
    final List<String> types = new ArrayList<>();
    final Map<String, Integer> pool = new TreeMap<>();
    /** Per type and ship: the fleet gain in a fight (share x deployment points), supplies and fuel saved, burn added. */
    final float[][] value, saved;
    final int[][] burn;
    private final boolean[][] fits;
    private final float[] base, baseDp, baseCost;
    private final int[] baseBurn;
    private final float dpWeight;
    /** The slowest ship left out of the placement (its burn can't be raised here). */
    private int otherBurn = Integer.MAX_VALUE;
    private int next;
    boolean done;
    /** Member id -> the alteration after placement ("" = none), only where it changes. */
    final Map<String, String> target = new LinkedHashMap<>();
    final List<String> moves = new ArrayList<>(), unused = new ArrayList<>();
    private final Map<String, ShipVariantAPI> planned = new HashMap<>();

    JAOAlterations(JAOFleetPlan fleet, CargoAPI cargo, CargoAPI storage, MarketAPI market) {
        this.fleet = fleet;
        this.cargo = cargo;
        this.storage = storage;
        this.market = market;
        float dp = 0f;
        for (JAOFleetPlan.ShipPlan s : fleet.ships) {
            FleetMemberAPI m = s.member;
            if (m == null || m.isFighterWing()) continue;
            if (!s.support() && !m.isMothballed()) dp += m.getDeploymentPointsCost();
            ShipVariantAPI v = fleet.variantOf.apply(m);
            String has = on(v);
            boolean out = s.locked || s.keep || m.isMothballed() || v.hasTag(VOID);
            if (!out && has != null) out = JAORatings.ruleMatches("alteration_manual", has) || v.getPermaMods().contains(has)
                    || v.getHullSpec().isBuiltInMod(has) || !JAORatAlter.canRemove(has, m, v, market);
            if (out) { otherBurn = Math.min(otherBurn, burnOf(m)); continue; }
            ships.add(m);
            civilian.add(s.support());
            now.add(has);
            bare.add(has == null ? v.clone() : with(v, null));
            if (has != null) pool.merge(has, 1, Integer::sum);
        }
        for (HullModSpecAPI h : Global.getSettings().getAllHullModSpecs()) {
            if (!h.hasTag(TAG) || JAORatings.ruleMatches("alteration_manual", h.getId())) continue;
            int c = count(cargo, h.getId()) + count(storage, h.getId());
            if (c > 0) pool.merge(h.getId(), c, Integer::sum);
        }
        types.addAll(pool.keySet());
        int limit = 200;
        try { limit = Math.max(100, Global.getSettings().getBattleSize() / 2); } catch (Throwable ignored) { }
        dpWeight = dp > limit ? 1f : DP_SLACK;
        int nt = types.size(), n = ships.size();
        value = new float[nt][n]; saved = new float[nt][n]; burn = new int[nt][n]; fits = new boolean[nt][n];
        base = new float[n]; baseDp = new float[n]; baseCost = new float[n]; baseBurn = new int[n];
        done = n == 0 || nt == 0;
        if (!done && JAOSettled.same(JAOSettled.ALTERATIONS, state())) {
            done = true;
            for (String t : types) {
                int free = pool.get(t);
                for (String on : now) if (t.equals(on)) free--;
                if (free > 0) unused.add((free > 1 ? free + " " : "") + JAOSMods.name(t));
            }
            Global.getLogger(JAOAlterations.class).info("Auto Outfitting: alteration placement: the same ships and alterations as after the last Apply; nothing moves");
        }
    }

    /** The ships and alterations of this placement as they are now. */
    private String state() {
        List<String> l = new ArrayList<>();
        Map<String, Integer> all = new TreeMap<>();
        for (FleetMemberAPI m : JAOSettled.inFleet(ships)) {
            String has = on(m.getVariant());
            if (has != null) all.merge(has, 1, Integer::sum);
            l.add(JAOSettled.ship(m, has + (civilian.get(ships.indexOf(m)) ? " civilian" : "")));
        }
        for (HullModSpecAPI h : Global.getSettings().getAllHullModSpecs()) {
            if (!h.hasTag(TAG) || JAORatings.ruleMatches("alteration_manual", h.getId())) continue;
            int c = count(cargo, h.getId()) + count(storage, h.getId());
            if (c > 0) all.merge(h.getId(), c, Integer::sum);
        }
        l.add("items " + all);
        return JAOSettled.state(l);
    }

    /** After Apply: the next run moves nothing while this stays the same. */
    void settle() { JAOSettled.keep(JAOSettled.ALTERATIONS, state()); }

    /** True when there are alterations to place. */
    boolean any() { return !types.isEmpty(); }

    private static int burnOf(FleetMemberAPI m) {
        try { return Math.round(m.getStats().getMaxBurnLevel().getModifiedValue()); } catch (Throwable t) { return Integer.MAX_VALUE; }
    }

    /** A copy of the loadout with this alteration in place of any other (null: none); wings past the last bay come off. */
    static ShipVariantAPI with(ShipVariantAPI v, String id) {
        ShipVariantAPI c = v.clone();
        for (String h : new ArrayList<>(c.getHullMods())) if (alteration(h)) c.removeMod(h);
        if (id != null) c.addMod(id);
        int bays = Global.getSettings().computeNumFighterBays(c);
        for (int i = c.getWings().size() - 1; i >= bays; i--) if (JAOFleetApply.wingAt(c, i) != null) c.setWingId(i, null);
        return c;
    }

    /** Scores ships and alterations for about budgetMs; true when placement is done. */
    boolean step(long budgetMs) {
        if (done) return true;
        long end = System.nanoTime() + budgetMs * 1_000_000L;
        int n = ships.size(), cells = n * (types.size() + 1);
        while (next < cells && System.nanoTime() < end) {
            int s = next % n, t = next / n - 1;
            next++;
            FleetMemberAPI m = ships.get(s);
            try {
                if (t >= 0 && !JAORatAlter.canInstall(types.get(t), m, bare.get(s), market)) continue;
                ShipVariantAPI v = t < 0 ? bare.get(s) : with(bare.get(s), types.get(t));
                // an added bay is scored with the wing of the first bay in it (the plan fills it later)
                if (t >= 0) {
                    int b0 = Global.getSettings().computeNumFighterBays(bare.get(s)), b1 = Global.getSettings().computeNumFighterBays(v);
                    String wing = b1 > b0 && b0 > 0 && !civilian.get(s) && !v.getNonBuiltInWings().isEmpty() ? v.getNonBuiltInWings().get(0) : null;
                    if (wing != null && !wing.isEmpty() && !JAOCompat.boundWing(wing)) v.setWingId(b0, wing);
                }
                FleetMemberAPI x = Global.getFactory().createFleetMember(FleetMemberType.SHIP, v.clone());
                x.updateStats();
                int b = burnOf(x);
                float dp = Math.max(1f, x.getDeploymentPointsCost());
                float cost = x.getStats().getSuppliesPerMonth().getModifiedValue() * SUPPLY + x.getFuelUse() * FUEL;
                float score = civilian.get(s) ? 0f : fleet.scoreVariant(m, v);
                if (t < 0) { base[s] = score; baseDp[s] = dp; baseCost[s] = cost; baseBurn[s] = b; continue; }
                fits[t][s] = true;
                burn[t][s] = b - baseBurn[s];
                saved[t][s] = baseCost[s] - cost;
                value[t][s] = civilian.get(s) || base[s] <= 0f ? 0f : gain(score / base[s], baseDp[s], dp, dpWeight);
            } catch (Throwable e) {
                Global.getLogger(JAOAlterations.class).warn("Auto Outfitting: alteration placement couldn't score " + m.getShipName(), e);
                if (t >= 0) fits[t][s] = false;
            }
        }
        if (next < cells) return false;
        finish();
        return true;
    }

    /**
     * What an alteration adds to the fleet on a ship: its build score share over its deployment point share (weighted by
     * dpWeight), as a gain, times the ship's deployment points. 0 under MIN_GAIN. Pure.
     */
    static float gain(float score, float dp, float dpWith, float dpWeight) {
        float g = score / (1f + (dpWith / dp - 1f) * dpWeight) - 1f;
        return g < MIN_GAIN ? 0f : g * dp;
    }

    String progress() {
        int cells = ships.size() * (types.size() + 1);
        return "Placing alterations (" + Math.min(next + 1, cells) + " of " + cells + ")";
    }

    /**
     * The slowest ships' burn: while every ship at the fleet's lowest burn can be raised (civilian, free, the alteration
     * fits, enough of them), they all get one. ship burns in b; floor: the slowest ship that can't change. place[s] is the
     * type given to ship s (-1 free). Pure.
     */
    static void burnPass(int[][] add, int[] b, boolean[] may, int floor, int[] avail, int[] place) {
        while (true) {
            int low = Integer.MAX_VALUE;
            for (int x : b) low = Math.min(low, x);
            if (b.length == 0 || low >= floor) return;
            List<Integer> group = new ArrayList<>();
            for (int s = 0; s < b.length; s++) if (b[s] == low) group.add(s);
            int[] left = avail.clone(), pick = new int[group.size()];
            for (int i = 0; i < pick.length; i++) {
                int s = group.get(i), best = -1;
                if (may[s] && place[s] < 0) for (int t = 0; t < add.length; t++) if (left[t] > 0 && add[t][s] > 0 && (best < 0 || add[t][s] > add[best][s])) best = t;
                if (best < 0) return;
                pick[i] = best;
                left[best]--;
            }
            for (int i = 0; i < pick.length; i++) {
                int s = group.get(i);
                place[s] = pick[i];
                b[s] += add[pick[i]][s];
                avail[pick[i]]--;
            }
        }
    }

    private void finish() {
        done = true;
        int n = ships.size(), nt = types.size();
        int[] avail = new int[nt], place = new int[n], left = new int[n];
        for (int t = 0; t < nt; t++) avail[t] = pool.getOrDefault(types.get(t), 0);
        java.util.Arrays.fill(place, -1);
        // 1. the fleet's burn level
        boolean[] may = new boolean[n];
        for (int s = 0; s < n; s++) may[s] = civilian.get(s);
        burnPass(burn, baseBurn.clone(), may, otherBurn, avail, place);
        // 2. warships in a fight, 3. supplies and fuel
        give(value, avail, place, left);
        give(saved, avail, place, left);
        // an alteration nobody took stays where it is
        for (int s = 0; s < n; s++) {
            int t = now.get(s) == null ? -1 : types.indexOf(now.get(s));
            if (place[s] < 0 && t >= 0 && avail[t] > 0) { place[s] = t; avail[t]--; }
        }
        for (int t = 0; t < nt; t++) if (avail[t] > 0) unused.add((avail[t] > 1 ? avail[t] + " " : "") + JAOSMods.name(types.get(t)));
        StringBuilder why = new StringBuilder();
        for (int s = 0; s < n; s++) {
            String after = place[s] < 0 ? null : types.get(place[s]), before = now.get(s);
            if (place[s] >= 0) why.append(why.length() == 0 ? "" : "; ").append(JAOOfficers.shipName(ships.get(s))).append(' ').append(after)
                    .append(" (fight ").append(Math.round(value[place[s]][s] * 100f) / 100f).append(", saved ").append(Math.round(saved[place[s]][s]))
                    .append(", burn ").append(burn[place[s]][s]).append(')');
            if (java.util.Objects.equals(after, before)) continue;
            FleetMemberAPI m = ships.get(s);
            target.put(m.getId(), after == null ? "" : after);
            planned.put(m.getId(), after == null ? bare.get(s) : with(bare.get(s), after));
            moves.add(JAOOfficers.shipName(m) + ": " + (after == null ? "" : "+" + JAOSMods.name(after)) + (before == null ? "" : (after == null ? "" : ", ") + "-" + JAOSMods.name(before)));
        }
        if (!planned.isEmpty()) {
            java.util.function.Function<FleetMemberAPI, ShipVariantAPI> live = fleet.variantOf;
            fleet.variantOf = m -> {
                ShipVariantAPI v = planned.get(m.getId());
                return v != null ? v : live.apply(m);
            };
        }
        Global.getLogger(JAOAlterations.class).info("Auto Outfitting: alteration placement (deployment points weigh " + dpWeight + "): " + why
                + (unused.isEmpty() ? "" : "; not placed: " + String.join(", ", unused)));
    }

    /** One value table's placements on the free ships (JAOAugments.assign, one slot a ship); staying put counts STAY more.
     *  0.5.137: searched from where they are as well; that result stands unless the other one is better. */
    private void give(float[][] v, int[] avail, int[] place, int[] left) {
        int n = ships.size(), nt = types.size();
        float[][] x = new float[nt][n];
        List<Set<Integer>> has = new ArrayList<>();
        for (int s = 0; s < n; s++) {
            left[s] = place[s] < 0 ? 1 : 0;
            has.add(new HashSet<>());
            for (int t = 0; t < nt; t++) x[t][s] = !fits[t][s] ? 0f : v[t][s] > 0f && types.get(t).equals(now.get(s)) ? v[t][s] * (1f + STAY) : v[t][s];
        }
        List<int[]> start = new ArrayList<>();
        for (int s = 0; s < n; s++) if (left[s] > 0 && types.contains(now.get(s))) start.add(new int[]{types.indexOf(now.get(s)), s});
        int[] avail2 = avail.clone(), left2 = left.clone();
        List<Set<Integer>> has2 = new ArrayList<>();
        for (int s = 0; s < n; s++) has2.add(new HashSet<>());
        List<int[]> fresh = JAOAugments.assign(x, avail, left, has), kept = JAOAugments.assign(x, avail2, left2, has2, start);
        if (total(x, kept) >= total(x, fresh) * 0.9999f - 1e-6f) {
            fresh = kept;
            System.arraycopy(avail2, 0, avail, 0, avail.length);
            System.arraycopy(left2, 0, left, 0, left.length);
        }
        for (int[] p : fresh) place[p[1]] = p[0];
    }

    private static float total(float[][] v, List<int[]> placed) {
        float sum = 0f;
        for (int[] p : placed) sum += v[p[0]][p[1]];
        return sum;
    }

    /** Nothing moves (the placement failed). */
    void drop() {
        done = true;
        target.clear();
        moves.clear();
        planned.clear();
    }

    /**
     * Moves the alterations the way RAT's button does, before the fits: first off the ships that give one up, the items
     * into cargo, then onto their new ships from cargo, then storage. live: the loadout to change. Returns how many were installed.
     */
    int apply(java.util.function.Function<FleetMemberAPI, ShipVariantAPI> live) {
        if (target.isEmpty()) return 0;
        Set<String> inFleet = new HashSet<>();
        for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) inFleet.add(m.getId());
        for (FleetMemberAPI m : ships) {
            if (!target.containsKey(m.getId()) || !inFleet.contains(m.getId())) continue;
            try {
                ShipVariantAPI v = live.apply(m);
                String had = on(v);
                if (had == null || had.equals(target.get(m.getId())) || JAORatings.ruleMatches("alteration_manual", had) || !JAORatAlter.canRemove(had, m, v, market)) continue;
                v.removeMod(had);
                cargo.addSpecial(new SpecialItemData(ITEM, had), 1f);
                JAORatAlter.removed(had, m, v, market);
            } catch (Throwable t) {
                Global.getLogger(JAOAlterations.class).error("Auto Outfitting: couldn't take the alteration off " + m.getShipName(), t);
            }
        }
        int installed = 0;
        for (FleetMemberAPI m : ships) {
            String id = target.get(m.getId());
            if (id == null || id.isEmpty() || !inFleet.contains(m.getId())) continue;
            try {
                ShipVariantAPI v = live.apply(m);
                if (on(v) != null || !JAORatAlter.canInstall(id, m, v, market)) {
                    Global.getLogger(JAOAlterations.class).warn("Auto Outfitting: " + id + " can't go on " + m.getShipName() + " any more; left in cargo");
                    continue;
                }
                if (!take(cargo, storage, id)) {
                    Global.getLogger(JAOAlterations.class).warn("Auto Outfitting: " + id + " for " + m.getShipName() + " wasn't in cargo or storage any more");
                    continue;
                }
                v.addMod(id);
                installed++;
            } catch (Throwable t) {
                Global.getLogger(JAOAlterations.class).error("Auto Outfitting: couldn't put " + id + " on " + m.getShipName(), t);
            }
        }
        for (FleetMemberAPI m : ships) if (target.containsKey(m.getId())) try { m.updateStats(); } catch (Throwable ignored) { }
        Global.getLogger(JAOAlterations.class).info("Auto Outfitting: alterations placed: " + String.join("; ", moves));
        return installed;
    }
}
