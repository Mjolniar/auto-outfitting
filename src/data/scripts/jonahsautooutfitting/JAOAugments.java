package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * ESR augment placement for Optimize fleet (0.5.52, user 11/15: every Extra System Reloaded augment goes to the ship where
 * it does the most for the fleet; "Place augments" in the Optimize fleet panel, on by default, shown with ESR installed).
 *  - Only at a friendly market with a spaceport, where ESR's Extra Systems bay is (installing there is free).
 *  - Augments that move: those in fleet cargo, in this market's storage, and on the fleet's warships. With ESR's
 *    "Removing destroys the augment" on, installed augments stay where they are and only free slots are filled.
 *  - Ships that take one: warships in the plan that aren't locked or mothballed; slots by hull size (ESR's settings),
 *    one of each augment per ship, ESR's own requirement (ship system, phase, fighter bays, missile slots).
 *  - Each augment on each ship is worth the ship's build score holding it minus without (JAOFleetPlan.scoreWithAugments).
 *    The best pairs are taken first; an augment already on a ship counts STAY more there. An installed augment that
 *    isn't placed elsewhere and isn't pushed out of its slot stays where it is.
 *  - The fleet plan then fits every ship for its new augments; Apply moves them after the refit.
 *  - "Fabricate augments" (0.5.126, FABRICATE): free slots left after placement get augments made at ESR's price.
 */
final class JAOAugments {
    /** A move must gain more than this share over staying put. */
    static final float STAY = 0.03f;
    /** Sector persistent data key of the "Place augments" box (per save; on by default). */
    static final String PLACE = "jao_placeAugments";

    final JAOFleetPlan fleet;
    final CargoAPI cargo, storage;
    final List<FleetMemberAPI> ships = new ArrayList<>();
    final List<Set<String>> now = new ArrayList<>(), fixed = new ArrayList<>();
    final List<String> types = new ArrayList<>();
    /** Augments free to place by id: cargo, storage, and installed ones that may move. */
    final Map<String, Integer> pool = new TreeMap<>();
    int[] slots;
    float[] base;
    float[][] value;
    private int next;
    boolean done;
    /** Member id -> the ship's augments after placement, only where they change. */
    final Map<String, Set<String>> target = new LinkedHashMap<>();
    /** "Ship: +Augment, -Augment" lines for the panel and log. */
    final List<String> moves = new ArrayList<>();
    /** ESR's hullmod and owner tag again on every ship whose augments changed (after the refit screen saved its copy). */
    void resync() {
        for (FleetMemberAPI m : ships) if (target.containsKey(m.getId())) JAOEsr.sync(m);
    }

    /** True when there are augments to place (in cargo, storage or on the warships). */
    boolean any() { return !types.isEmpty(); }

    /** Augments not placed: no ship gains from them, or no free slot on a ship without one. */
    final List<String> unused = new ArrayList<>();

    /**
     * 0.5.126 (user 12/11: "creating augments if we have an orbital works/the building that creates them"): "Fabricate
     * augments" in the panel, per save, off by default. At a market where ESR makes augments, a warship's free slot
     * (after the augments the fleet already owns are placed) gets a new one when its gain in the ship's build score per
     * 10,000 credits reaches the upgrade levels' minimum (jao_esrMinGainPct). Best first: gain share per credit times
     * the ship's deployment points. Paid in credits at ESR's price, from the credit limit, ahead of shop items. The
     * items are made on Apply, each right before it is installed.
     */
    static final String FABRICATE = "jao_fabAugments";

    static boolean fabricate() {
        try { return Boolean.TRUE.equals(Global.getSector().getPersistentData().get(FABRICATE)); } catch (Throwable t) { return false; }
    }

    final MarketAPI market;
    /** Credits fabrication may spend (0: off or no fabrication here). */
    final double fabCredits;
    /** ESR's price per entry of types (0: not made here). */
    int[] fabPrice = new int[0];
    /** Augments the plan makes: id -> count, and each one's price. */
    final Map<String, Integer> fabPlanned = new TreeMap<>(), fabPriceOf = new TreeMap<>();
    /** Credits the planned fabrication costs; then what Apply made and paid. */
    double fabSpent, fabPaid;
    int fabMade;

    /** Augments the plan makes. */
    int fabCount() {
        int n = 0;
        for (int c : fabPlanned.values()) n += c;
        return n;
    }

    /** "2 Cryo-Flux Exchanger, 1 Vent Thrusters", empty with none. */
    String fabText() {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : fabPlanned.entrySet()) parts.add(e.getValue() + " " + JAOEsr.name(e.getKey()));
        return String.join(", ", parts);
    }

    /**
     * Augments to make for free slots: v[t][s] is type t's gain on ship s (0 or less: not there), base[s] the ship's
     * build score, price[t] the type's price (0 or less: not made), dp[s] the ship's deployment points, left[s] its free
     * slots, has[s] the types it holds. Best first by gain share per 10,000 credits (at least minGain) times deployment
     * points, while the credits last. Returns {type, ship} pairs; left and has are updated. Pure.
     */
    static List<int[]> fabPlan(float[][] v, float[] base, int[] price, float[] dp, int[] left, List<Set<Integer>> has, double credits, float minGain) {
        List<int[]> made = new ArrayList<>();
        int types = v.length, ships = types == 0 ? 0 : v[0].length;
        while (true) {
            int bt = -1, bs = -1;
            float best = 0f;
            for (int t = 0; t < types; t++) {
                if (price[t] <= 0 || price[t] > credits + 0.5) continue;
                for (int s = 0; s < ships; s++) {
                    if (left[s] <= 0 || has.get(s).contains(t)) continue;
                    float r = JAOUpgrades.per10k(v[t][s], base[s], price[t], minGain) * Math.max(1f, dp[s]);
                    if (r > best) { best = r; bt = t; bs = s; }
                }
            }
            if (bt < 0) break;
            made.add(new int[]{bt, bs});
            has.get(bs).add(bt);
            left[bs]--;
            credits -= price[bt];
        }
        return made;
    }

    static boolean place() {
        try { return !Boolean.FALSE.equals(Global.getSector().getPersistentData().get(PLACE)); } catch (Throwable t) { return true; }
    }

    static void setPlace(boolean on) {
        try { Global.getSector().getPersistentData().put(PLACE, on); } catch (Throwable ignored) { }
    }

    /** ESR's Extra Systems bay is here: a friendly market with a spaceport. */
    static boolean bayHere(MarketAPI market) {
        try {
            return market != null && market.hasSpaceport() && !market.getFaction().isHostileTo(Factions.PLAYER);
        } catch (Throwable t) {
            return false;
        }
    }

    JAOAugments(JAOFleetPlan fleet, CargoAPI cargo, CargoAPI storage, MarketAPI market, double fabCredits) {
        this.fleet = fleet;
        this.cargo = cargo;
        this.storage = storage;
        this.market = market;
        this.fabCredits = fabCredits > 0 && JAOEsr.canFabricate(market) ? fabCredits : 0;
        boolean destroys = JAOEsr.removalDestroys();
        for (JAOFleetPlan.ShipPlan s : fleet.ships) {
            FleetMemberAPI m = s.member;
            if (s.support() || s.locked || s.hired || m == null || m.isFighterWing() || m.isMothballed()) continue;
            int n = JAOEsr.slots(m.getHullSpec().getHullSize());
            Set<String> has = new LinkedHashSet<>(JAOEsr.installed(m));
            if (n <= 0 && has.isEmpty()) continue;
            ships.add(m);
            now.add(has);
            // 0.5.101: an augment AO has no numbers for (a later ESR) stays where it is
            Set<String> stays = destroys ? new LinkedHashSet<>(has) : new LinkedHashSet<>();
            for (String id : has) if (!java.util.Arrays.asList(JAOEsr.IDS).contains(id)) stays.add(id);
            fixed.add(stays);
            if (!destroys) for (String id : has) if (java.util.Arrays.asList(JAOEsr.IDS).contains(id)) pool.merge(id, 1, Integer::sum);
        }
        for (String id : JAOEsr.IDS) {
            int c = JAOEsr.count(cargo, id) + JAOEsr.count(storage, id);
            if (c > 0) pool.merge(id, c, Integer::sum);
        }
        // 0.5.126: with fabrication, every augment the credits can pay for is scored too
        Map<String, Integer> prices = new TreeMap<>();
        if (this.fabCredits > 0) for (String id : JAOEsr.IDS) {
            int p = JAOEsr.fabPrice(id, market);
            if (p > 0 && p != Integer.MAX_VALUE && p <= this.fabCredits + 0.5) prices.put(id, p);
        }
        for (String id : JAOEsr.IDS) if (pool.getOrDefault(id, 0) > 0 || prices.containsKey(id)) types.add(id);
        fabPrice = new int[types.size()];
        for (int t = 0; t < types.size(); t++) fabPrice[t] = prices.getOrDefault(types.get(t), 0);
        slots = new int[ships.size()];
        for (int i = 0; i < ships.size(); i++) slots[i] = JAOEsr.slots(ships.get(i).getHullSpec().getHullSize());
        base = new float[ships.size()];
        value = new float[types.size()][ships.size()];
        done = ships.isEmpty() || types.isEmpty();
        if (done) finish();
    }

    /** Scores pairs for about budgetMs; true when placement is done. */
    boolean step(long budgetMs) {
        if (done) return true;
        long end = System.nanoTime() + budgetMs * 1_000_000L;
        int n = ships.size(), cells = n * (types.size() + 1);
        while (next < cells && System.nanoTime() < end) {
            int s = next % n, t = next / n - 1;
            FleetMemberAPI m = ships.get(s);
            try {
                if (t < 0) base[s] = fleet.scoreWithAugments(m, fixed.get(s));
                else {
                    String id = types.get(t);
                    if (fixed.get(s).contains(id) || !JAOEsr.canInstall(m, id)) value[t][s] = -1f;
                    else {
                        Set<String> with = new LinkedHashSet<>(fixed.get(s));
                        with.add(id);
                        value[t][s] = fleet.scoreWithAugments(m, with) - base[s];
                    }
                }
            } catch (Throwable e) {
                Global.getLogger(JAOAugments.class).warn("Auto Outfitting: augment placement couldn't score " + m.getShipName(), e);
                if (t >= 0) value[t][s] = -1f;
            }
            next++;
        }
        if (next < cells) return false;
        finish();
        return true;
    }

    String progress() {
        int n = Math.max(1, ships.size()), cells = n * (types.size() + 1);
        return "Placing augments (" + Math.min(next, cells) + " of " + cells + ")";
    }

    /**
     * Placements for the best total value: v[t][s] is augment type t on ship s (0 or less: not there), avail[t] items of
     * each type, left[s] free slots, has[s] the types a ship holds already (one of each per ship). Best pair first, then
     * swaps of two placements' types, moves to a free slot and trades for an unplaced type while they gain. Returns
     * {type, ship} pairs; avail, left and has are updated.
     */
    static List<int[]> assign(float[][] v, int[] avail, int[] left, List<Set<Integer>> has) { return assign(v, avail, left, has, null); }

    /** start: {type, ship} pairs placed before the rest (what the ships carry now); pairs that can't stand are left out. */
    static List<int[]> assign(float[][] v, int[] avail, int[] left, List<Set<Integer>> has, List<int[]> start) {
        int types = v.length, ships = types == 0 ? 0 : v[0].length;
        List<int[]> placed = new ArrayList<>();
        if (start != null) for (int[] a : start) {
            if (avail[a[0]] <= 0 || left[a[1]] <= 0 || has.get(a[1]).contains(a[0]) || v[a[0]][a[1]] <= 0f) continue;
            placed.add(new int[]{a[0], a[1]});
            has.get(a[1]).add(a[0]);
            left[a[1]]--;
            avail[a[0]]--;
        }
        while (true) {
            int bt = -1, bs = -1;
            float best = 0f;
            for (int t = 0; t < types; t++) {
                if (avail[t] <= 0) continue;
                for (int s = 0; s < ships; s++) if (left[s] > 0 && !has.get(s).contains(t) && v[t][s] > best) { best = v[t][s]; bt = t; bs = s; }
            }
            if (bt < 0) break;
            placed.add(new int[]{bt, bs});
            has.get(bs).add(bt);
            left[bs]--;
            avail[bt]--;
        }
        for (int iter = 0; iter < 200; iter++) {
            boolean better = false;
            for (int i = 0; i < placed.size(); i++) {
                for (int j = i + 1; j < placed.size(); j++) {
                    int[] a = placed.get(i), b = placed.get(j);
                    int ta = a[0], sa = a[1], tb = b[0], sb = b[1];
                    if (sa == sb || ta == tb || has.get(sa).contains(tb) || has.get(sb).contains(ta)) continue;
                    if (v[tb][sa] <= 0f || v[ta][sb] <= 0f) continue;
                    if (v[tb][sa] + v[ta][sb] > (v[ta][sa] + v[tb][sb]) * 1.0001f + 1e-6f) {
                        has.get(sa).remove(ta); has.get(sa).add(tb);
                        has.get(sb).remove(tb); has.get(sb).add(ta);
                        a[0] = tb; b[0] = ta;
                        better = true;
                    }
                }
            }
            for (int[] a : placed) {
                for (int s = 0; s < ships; s++) {
                    if (s == a[1] || left[s] <= 0 || has.get(s).contains(a[0]) || v[a[0]][s] <= v[a[0]][a[1]] * 1.0001f + 1e-6f) continue;
                    has.get(a[1]).remove(a[0]); left[a[1]]++;
                    has.get(s).add(a[0]); left[s]--;
                    a[1] = s;
                    better = true;
                }
                for (int t = 0; t < types; t++) {
                    if (avail[t] <= 0 || t == a[0] || has.get(a[1]).contains(t) || v[t][a[1]] <= v[a[0]][a[1]] * 1.0001f + 1e-6f) continue;
                    has.get(a[1]).remove(a[0]); avail[a[0]]++;
                    has.get(a[1]).add(t); avail[t]--;
                    a[0] = t;
                    better = true;
                }
            }
            if (!better) break;
        }
        return placed;
    }

    private void finish() {
        done = true;
        int n = ships.size(), nt = types.size();
        // staying put counts STAY more
        float[][] v = new float[nt][n];
        for (int t = 0; t < nt; t++) for (int s = 0; s < n; s++) {
            float x = value[t][s];
            v[t][s] = x > 0f && now.get(s).contains(types.get(t)) ? x * (1f + STAY) : x;
        }
        int[] availT = new int[nt], left = new int[n];
        for (int t = 0; t < nt; t++) availT[t] = pool.getOrDefault(types.get(t), 0);
        List<Set<Integer>> hasT = new ArrayList<>();
        for (int s = 0; s < n; s++) {
            Set<Integer> h = new LinkedHashSet<>();
            for (String id : fixed.get(s)) if (types.contains(id)) h.add(types.indexOf(id));
            hasT.add(h);
            left[s] = slots[s] - fixed.get(s).size();
        }
        assign(v, availT, left, hasT);
        List<Set<String>> has = new ArrayList<>();
        for (int s = 0; s < n; s++) {
            Set<String> h = new LinkedHashSet<>(fixed.get(s));
            for (int t : hasT.get(s)) h.add(types.get(t));
            has.add(h);
        }
        Map<String, Integer> avail = new TreeMap<>();
        for (int t = 0; t < nt; t++) avail.put(types.get(t), availT[t]);
        // an installed augment nobody placed stays on its ship while it has a slot
        for (int s = 0; s < n; s++) {
            for (String id : now.get(s)) {
                if (has.get(s).contains(id) || left[s] <= 0 || avail.getOrDefault(id, 0) <= 0) continue;
                has.get(s).add(id);
                left[s]--;
                avail.merge(id, -1, Integer::sum);
            }
        }
        // 0.5.126: free slots that are left get augments made for them (a type with a spare item is not made)
        if (fabCredits > 0 && n > 0) {
            int[] price = new int[nt];
            for (int t = 0; t < nt; t++) price[t] = avail.getOrDefault(types.get(t), 0) > 0 ? 0 : fabPrice[t];
            float[] dp = new float[n];
            List<Set<Integer>> hasIdx = new ArrayList<>();
            for (int s = 0; s < n; s++) {
                dp[s] = ships.get(s).getDeploymentPointsCost();
                Set<Integer> h = new LinkedHashSet<>();
                for (String id : has.get(s)) if (types.contains(id)) h.add(types.indexOf(id));
                hasIdx.add(h);
            }
            for (int[] m : fabPlan(value, base, price, dp, left, hasIdx, fabCredits, JAOSettings.esrMinGain)) {
                String id = types.get(m[0]);
                has.get(m[1]).add(id);
                fabPlanned.merge(id, 1, Integer::sum);
                fabPriceOf.put(id, price[m[0]]);
                fabSpent += price[m[0]];
            }
        }
        for (Map.Entry<String, Integer> e : avail.entrySet()) if (e.getValue() > 0) unused.add(e.getValue() + " " + JAOEsr.name(e.getKey()));
        for (int s = 0; s < n; s++) {
            Set<String> after = has.get(s), before = now.get(s);
            if (after.equals(before)) continue;
            target.put(ships.get(s).getId(), after);
            List<String> parts = new ArrayList<>();
            for (String id : after) if (!before.contains(id)) parts.add("+" + JAOEsr.name(id));
            for (String id : before) if (!after.contains(id)) parts.add("-" + JAOEsr.name(id));
            moves.add(JAOOfficers.shipName(ships.get(s)) + ": " + String.join(", ", parts));
        }
        fleet.augmentPlan.putAll(target);
        if (!moves.isEmpty()) Global.getLogger(JAOAugments.class).info("Auto Outfitting: augment placement: " + String.join("; ", moves));
        if (fabCredits > 0) Global.getLogger(JAOAugments.class).info("Auto Outfitting: augment fabrication planned: " + (fabPlanned.isEmpty() ? "none" : fabText())
                + " for " + Math.round(fabSpent) + " of " + Math.round(fabCredits) + " credits, minimum gain " + JAOSettings.esrMinGain + " per 10,000 credits");
    }

    /** Takes the plan's fabrication back (a failed plan): no augment is made. */
    void dropFabrication() {
        fabPlanned.clear();
        fabPriceOf.clear();
        fabSpent = 0;
    }

    /**
     * Moves the augments (after the refit): first off the ships that give one up, into cargo, then onto their new ships
     * from cargo, then storage. Returns augments installed.
     */
    int apply() {
        if (target.isEmpty()) return 0;
        // only ships still in the fleet (the plan was made a moment ago; nothing moves for one that left)
        Set<String> inFleet = new java.util.HashSet<>();
        try {
            for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) inFleet.add(m.getId());
        } catch (Throwable t) {
            return 0;
        }
        Map<String, FleetMemberAPI> byId = new LinkedHashMap<>();
        for (FleetMemberAPI m : ships) if (inFleet.contains(m.getId())) byId.put(m.getId(), m);
        for (Map.Entry<String, Set<String>> e : target.entrySet()) {
            FleetMemberAPI m = byId.get(e.getKey());
            if (m == null) continue;
            for (String id : new ArrayList<>(JAOEsr.installed(m))) if (!e.getValue().contains(id)) JAOEsr.uninstall(m, id, cargo);
        }
        int installed = 0;
        Map<String, Integer> toMake = new TreeMap<>(fabPlanned);
        for (Map.Entry<String, Set<String>> e : target.entrySet()) {
            FleetMemberAPI m = byId.get(e.getKey());
            if (m == null) continue;
            Set<String> has = new LinkedHashSet<>(JAOEsr.installed(m));
            int free = JAOEsr.slots(m.getHullSpec().getHullSize()) - has.size();
            for (String id : e.getValue()) {
                if (has.contains(id)) continue;
                if (free <= 0 || !JAOEsr.canInstall(m, id)) {
                    Global.getLogger(JAOAugments.class).warn("Auto Outfitting: augment " + id + " doesn't fit " + m.getShipName() + " any more; left in cargo");
                    continue;
                }
                // 0.5.126: a planned augment that isn't owned is made now, at the planned price or less
                if (JAOEsr.count(cargo, id) + JAOEsr.count(storage, id) <= 0 && toMake.getOrDefault(id, 0) > 0) {
                    toMake.merge(id, -1, Integer::sum);
                    int p = JAOEsr.fabPrice(id, market);
                    float c0 = cargo.getCredits().get();
                    if (p <= fabPriceOf.getOrDefault(id, 0) && JAOEsr.canFabricate(market) && JAOEsr.fabricate(id, p, cargo, storage)) {
                        fabMade++;
                        fabPaid += c0 - cargo.getCredits().get();
                    } else Global.getLogger(JAOAugments.class).warn("Auto Outfitting: augment " + id + " for " + m.getShipName() + " couldn't be fabricated at the planned price; not made");
                }
                if (!JAOEsr.take(cargo, storage, id)) {
                    Global.getLogger(JAOAugments.class).warn("Auto Outfitting: augment " + id + " for " + m.getShipName() + " wasn't in cargo or storage any more");
                    continue;
                }
                if (JAOEsr.install(m, id)) { installed++; free--; has.add(id); }
                else cargo.addSpecial(new com.fs.starfarer.api.campaign.SpecialItemData(id, null), 1f);
            }
        }
        Global.getLogger(JAOAugments.class).info("Auto Outfitting: augments placed: " + String.join("; ", moves)
                + (fabPlanned.isEmpty() ? "" : "; fabricated " + fabMade + " of " + fabCount() + " for " + Math.round(fabPaid) + " credits"));
        return installed;
    }
}
