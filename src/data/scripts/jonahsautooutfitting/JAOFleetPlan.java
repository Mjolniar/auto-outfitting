package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.SubmarketAPI;
import com.fs.starfarer.api.characters.MutableCharacterStatsAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.loading.FighterWingSpecAPI;
import com.fs.starfarer.api.loading.HullModSpecAPI;
import com.fs.starfarer.api.loading.WeaponSlotAPI;
import com.fs.starfarer.api.loading.WeaponSpecAPI;
import com.fs.starfarer.api.plugins.AutofitPlugin.AutofitPluginDelegate;
import com.fs.starfarer.api.plugins.AutofitPlugin.AvailableFighter;
import com.fs.starfarer.api.plugins.AutofitPlugin.AvailableWeapon;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The whole fleet planned together (user 11/05: "scan the entire fleet, determine optimally what everything should be").
 * Every combat ship gets its Optimal fit from one shared stock, biggest ships first, balanced against the rest of the
 * plan (JAOFleetMix) rather than the fleet as it stands; then up to two more passes in which every ship sees all the
 * others and keeps its plan unless a new one scores KEEP better (JAOOptimizer.scoreAsIs). The first pass chooses
 * hullmods (and s-mods, when asked: story points shared across the fleet); later passes re-pick weapons and wings around
 * them. The same hulls, stock and blueprints give the same plan whatever is fitted now: what the ships carry goes into
 * the stock and every ship is planned from bare.
 *
 * Runs a little each frame (step) so the screen stays live. Used by Order fleet weapons (JAOFleetPlanner, blueprints
 * unlimited) and Optimize fleet (JAOFleetApply, what can be fitted here).
 */
final class JAOFleetPlan {
    static final int PASSES = 3;
    static final float KEEP = 0.01f;

    static final class ShipPlan {
        final FleetMemberAPI member;
        final String name;
        /** The planned variant (a copy, modules included); null until planned. */
        ShipVariantAPI plan;
        /** Stock entries the plan takes, one per unit (PlanWeapon / PlanFighter). */
        final List<Object> used = new ArrayList<>();
        List<JAOModel.W> ws = new ArrayList<>();
        JAOSMods.Plan smods;
        int newSmods;
        boolean failed;
        /** Bays the ship's own scripts fill (Nimbus drones on a Maquech): in the plan, never taken from stock or cargo. */
        final java.util.Set<Integer> scripted = new java.util.TreeSet<>();
        /** What the player should know about this ship's plan (bay rules, penalty hullmods its scripts add). */
        final List<String> notes = new ArrayList<>();
        /** A civilian hull: the logistics fit (campaign hullmods, no weapons, fleet-wide s-mods on keepers), planned once, outside the fleet's balance. */
        boolean civilian;
        /** 0.5.139: an armed civilian hull (JAOOptimizer.hauler): a full fit, after the warships. */
        boolean hauler;
        /** Not a warship: officers, alterations, augments and combat upgrades go to warships first (0.5.139). */
        boolean support() { return civilian || hauler; }
        /** Locked on the refit screen (JAOLocks, 0.5.21): its plan is the ship as it is, what it carries stays on it, and it still counts toward the balance. */
        boolean locked;
        /** Kept as it is like a locked ship, not by the player's lock (0.5.60: the refit screen's ship still on its stock variant). */
        boolean keep;
        /** 0.5.97: kept because the hull or variant has the game's no_autofit tag (JAOOptimizer.noAutofit). */
        boolean noAutofit;
        /** 0.5.136: a hired ship (JAOOptimizer.hired): nothing of the player's goes on it. */
        boolean hired;
        /** 0.5.57: credits the plan spends at shops for this ship, and on s-mod changes. */
        double buyCost, changeCost;
        /** 0.5.57: s-mods the plan takes off and builds in with credits (the game's Change s-mods), and the lines saying so. */
        final List<String> smodsRemoved = new ArrayList<>(), smodsBought = new ArrayList<>(), changeNotes = new ArrayList<>();
        /** 0.5.72: planning time (JAOPlanTimes): the ship's work before kinds (hull and modules), passes run. */
        final float work;
        int passesRun;

        ShipPlan(FleetMemberAPI member) {
            this.member = member;
            this.work = JAOPlanTimes.shipWork(member);
            this.name = member.getShipName() == null || member.getShipName().isEmpty() ? member.getHullSpec().getHullName() : member.getShipName();
        }
    }

    final List<ShipPlan> ships = new ArrayList<>();
    final List<AvailableWeapon> weapons;
    final List<AvailableFighter> fighters;
    final List<String> hullmods;
    /** Optimize fleet: hullmod rules of the place you're docked, s-mods if asked. */
    final boolean fit, smods;
    final MarketAPI market;
    final CampaignUIAPI.CoreUITradeMode tradeMode;
    final JAOAutofitPlugin plugin = new JAOAutofitPlugin(Global.getSector().getPlayerPerson());
    /** A ship as it is now (Optimize fleet: the refit screen's own copy for the ship it shows). */
    java.util.function.Function<FleetMemberAPI, ShipVariantAPI> variantOf = FleetMemberAPI::getVariant;
    /** Officer placement (0.5.39): member id -> the captain each ship is planned under, for ships whose captain changes (null: none). */
    final Map<String, com.fs.starfarer.api.characters.PersonAPI> captains = new HashMap<>();
    /** ESR augment placement (0.5.52): member id -> the augments the plan fits it with (only ships whose set changes). */
    final Map<String, java.util.Set<String>> augmentPlan = new HashMap<>();
    int pass, index, changedThisPass, storyPoints, failed;
    /**
     * Optimize fleet (0.5.57): the stock has shop entries (buying), s-mod changes for credits are open here and ticked
     * (changeSmods), and the credits the plan may still spend on both (biggest ships first). A ship whose fit would go
     * over is fitted again from what the fleet owns.
     */
    boolean buying, changeSmods;
    double creditsLeft = Double.MAX_VALUE;
    boolean done;
    long nanos;
    /** 0.5.66: kinds of weapons and LPCs in the stock (JAOPlanTimes). */
    final int kinds;
    private boolean timesRecorded;

    /** Distinct weapon and LPC ids a plan can pick from. */
    static int kinds(List<AvailableWeapon> weapons, List<AvailableFighter> fighters) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        if (weapons != null) for (AvailableWeapon w : weapons) if (w != null) ids.add("w:" + w.getId());
        if (fighters != null) for (AvailableFighter f : fighters) if (f != null) ids.add("f:" + f.getId());
        return ids.size();
    }

    /** A warship the passes plan (civilians are planned once, locked and kept ships not at all). */
    static boolean timed(ShipPlan s) { return !s.locked && !s.keep && !s.civilian; }

    /**
     * 0.5.72: work of the warship passes done so far (ship work x kinds^0.9), the wall clock at the first step, the
     * planner's estimate at the start (its own seconds), and the time left as shown (JAOPlanTimes.smooth).
     */
    private volatile float workDone;
    private long wallStart, shownAt;
    private float startCpu = -1f, startWall = -1f, shown = -1f;

    /** One pass of every warship, in work units. */
    float passWork() {
        float w = 0f;
        for (ShipPlan s : ships) if (timed(s)) w += s.work;
        return w * JAOPlanTimes.kindsFactor(kinds);
    }

    /**
     * Seconds left: the work still to do (this pass's remaining warships, then the passes still expected) at the rate the
     * ships done so far show, over the planner's share of the time so far.
     */
    float secondsLeft() {
        if (done) return 0f;
        float k = JAOPlanTimes.kindsFactor(kinds), rest = 0f, all = 0f;
        for (int i = 0; i < ships.size(); i++) {
            ShipPlan s = ships.get(i);
            if (!timed(s)) continue;
            all += s.work * k;
            if (i >= index) rest += s.work * k;
        }
        JAOPlanTimes.load();
        float left = rest + Math.max(0f, JAOPlanTimes.passes - pass - 1) * all;
        float cpu = nanos / 1e9f, wall = wallStart == 0L ? 0f : (System.nanoTime() - wallStart) / 1e9f;
        float rate = JAOPlanTimes.liveRate(cpu, workDone, Math.max(0.5f, startCpu / 3f));
        return left * rate / JAOPlanTimes.liveDuty(cpu, wall);
    }

    /** The time left as shown: counting down with the clock, no fast drops (JAOPlanTimes.smooth). */
    String timeLeft() {
        long now = System.nanoTime();
        float dt = shownAt == 0L ? 0f : (now - shownAt) / 1e9f;
        shownAt = now;
        shown = JAOPlanTimes.smooth(shown, secondsLeft(), dt);
        return JAOPlanTimes.text(shown);
    }

    /** The measured times into JAOPlanTimes once the plan is done (once, on the game's thread): one rate for the whole run. */
    private void recordTimes() {
        if (timesRecorded) return;
        timesRecorded = true;
        // 0.5.132: a run that took plans from the run before says nothing about planning speed
        if (keptHits > 0) {
            Global.getLogger(JAOFleetPlan.class).info("Auto Outfitting: " + keptHits + " plans of the run before were used again; this run's time is not learned");
            return;
        }
        try {
            float cpu = nanos / 1e9f, wall = wallStart == 0L ? cpu : (System.nanoTime() - wallStart) / 1e9f;
            int n = 0;
            for (ShipPlan s : ships) if (s.passesRun > 0 && timed(s)) n++;
            float before = JAOPlanTimes.rate, dutyBefore = JAOPlanTimes.duty;
            JAOPlanTimes.recordRun(cpu, wall, workDone, pass);
            JAOPlanTimes.save();
            Global.getLogger(JAOFleetPlan.class).info("Auto Outfitting: planning took " + Math.round(wall) + " s (planner " + Math.round(cpu) + " s) for " + n
                    + " warships, " + pass + " passes, " + kinds + " kinds of weapons and LPCs (estimated " + Math.round(startWall) + " s, planner "
                    + Math.round(startCpu) + " s at the start); rate " + before + " -> " + JAOPlanTimes.rate + ", share " + dutyBefore + " -> " + JAOPlanTimes.duty);
        } catch (Throwable t) {
            Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't record the planning times", t);
        }
    }

    JAOFleetPlan(List<FleetMemberAPI> members, List<AvailableWeapon> weapons, List<AvailableFighter> fighters, boolean fit, boolean smods,
                 MarketAPI market, CampaignUIAPI.CoreUITradeMode tradeMode) {
        this.weapons = weapons; this.fighters = fighters; this.fit = fit; this.smods = smods;
        this.market = market; this.tradeMode = tradeMode;
        this.kinds = kinds(weapons, fighters);
        this.hullmods = new ArrayList<>(new java.util.TreeSet<>(Global.getSector().getPlayerFaction().getKnownHullMods()));
        // one Optimize fleet spends story points down to the reserve, or at most jao_smodFleetMax of them when set (0.5.30; 0 = no cap since 0.5.35)
        this.storyPoints = spendable(Global.getSector().getPlayerStats().getStoryPoints(), JAOSettings.smodReserve, JAOSettings.smodFleetMax);
        // 0.5.59 (user 11/16): the flagship picks first, then biggest ships; a special hull (JAOOptimizer.special) before
        // others of its size
        List<FleetMemberAPI> order = new ArrayList<>(members);
        order.sort(Comparator.comparingInt((FleetMemberAPI m) -> m.isFlagship() && JAOSettings.flagshipBalanced ? 0 : 1)
                .thenComparingInt(m -> -m.getHullSpec().getHullSize().ordinal())
                .thenComparingInt(m -> JAOOptimizer.special(m.getHullSpec()) ? 0 : 1)
                .thenComparing(m -> -m.getDeploymentPointsCost()).thenComparing(m -> m.getShipName() == null ? "" : m.getShipName())
                .thenComparing(FleetMemberAPI::getId));
        for (FleetMemberAPI m : order) {
            ShipPlan s = new ShipPlan(m);
            s.civilian = JAOSettings.civilianLogistics && JAOOptimizer.civilian(m.getHullSpec());
            s.hauler = JAOSettings.civilianLogistics && !s.civilian && JAOOptimizer.hauler(m.getHullSpec());
            s.locked = JAOLocks.locked(m);
            if (s.locked) locked++;
            // 0.5.97: hulls the game's fleet autofit leaves alone stay as they are
            else if (JAOOptimizer.noAutofit(m)) { s.noAutofit = true; s.keep = true; s.hired = JAOOptimizer.hired(m); }
            ships.add(s);
        }
        // warships first, then civilians (0.5.34): the story points one Optimize fleet may spend go to warships before
        // civilians' fleet-wide s-mods (a civilian capital used up the per-run cap before any warship was planned)
        ships.sort(Comparator.comparingInt((ShipPlan s) -> s.civilian ? 2 : s.hauler && !(s.member.isFlagship() && JAOSettings.flagshipBalanced) ? 1 : 0));
        done = ships.isEmpty();
    }

    /**
     * Story points the plan works with: the player's, cut to the reserve plus the per-run cap (0 = no cap: down to the
     * reserve). The s-mod limit (JAOOptimizer.smodLimit) takes the reserve off again, so a plan spends at most perRun.
     */
    static int spendable(int have, int reserve, int perRun) {
        if (perRun <= 0) return Math.max(0, have);
        return Math.max(0, Math.min(have, reserve + perRun));
    }

    /**
     * The rest of the fleet's utility hullmods for a civilian's logistics fit (JAOUtility, 0.5.31): civilians already
     * planned count with their plan, every other ship as it is now.
     */
    private JAOUtility.Others utilityOthers(ShipPlan self) {
        JAOUtility.Others o = new JAOUtility.Others();
        try {
            Map<String, ShipPlan> byId = new HashMap<>();
            for (ShipPlan t : ships) byId.put(t.member.getId(), t);
            for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
                if (m.getId().equals(self.member.getId())) continue;
                ShipPlan t = byId.get(m.getId());
                float[] u = t != null && t.civilian && t.plan != null ? planUtility(t) : JAOUtility.read(m.getStats());
                o.add(u, JAOUtility.followsBurn(m), m.isMothballed(), m.getRepairTracker().getCR() >= JAOUtility.HRS_MIN_CR);
            }
        } catch (Throwable t) {
            Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't read the fleet's utility hullmods for " + self.name, t);
        }
        return o;
    }

    private final Map<ShipPlan, Object[]> planUtility = new HashMap<>();

    /** A planned ship's utility numbers, from a scratch member of its plan (kept until the plan changes). */
    private float[] planUtility(ShipPlan t) {
        Object[] c = planUtility.get(t);
        if (c != null && c[0] == t.plan) return (float[]) c[1];
        float[] u = JAOUtility.read(Global.getFactory().createFleetMember(com.fs.starfarer.api.fleet.FleetMemberType.SHIP, t.plan.clone()).getStats());
        planUtility.put(t, new Object[]{t.plan, u});
        return u;
    }

    /** Ships locked on the refit screen. */
    int locked;
    private boolean lockedReady;

    /**
     * Locked ships before any planning: each keeps its own fit as its plan, what it carries leaves the shared stock, and
     * its weapons count in the fleet's balance from the first ship planned on.
     */
    private void readyLocked() {
        lockedReady = true;
        for (ShipPlan s : ships) {
            if (!s.locked && !s.keep) continue;
            try {
                ShipVariantAPI v = variantOf.apply(s.member).clone();
                keepOwn(s.member);
                s.plan = v;
                s.ws = s.civilian ? new ArrayList<>() : JAOFleetContext.weaponsOf(v);
            } catch (Throwable t) {
                s.failed = true;
                failed++;
                Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't read locked ship " + s.name, t);
            }
        }
    }

    /** Plans ships until budgetMs has gone by; true when the whole plan is done. */
    boolean step(long budgetMs) {
        if (!lockedReady) readyLocked();
        long t0 = System.nanoTime(), end = t0 + budgetMs * 1_000_000L;
        if (wallStart == 0L) {
            wallStart = t0;
            JAOPlanTimes.load();
            startCpu = passWork() * JAOPlanTimes.rate * JAOPlanTimes.passes;
            startWall = startCpu / JAOPlanTimes.duty;
        }
        // 0.5.40: on a worker thread in turns with the game's (JAOCoop), so a ship whose fit takes seconds doesn't
        // freeze the screen; the progress line updates between slices
        if (JAOCoop.enabled && !done && coop == null && !coopStarted) {
            coopStarted = true;
            try {
                coop = new JAOCoop(() -> { while (!done) { advance(); JAOCoop.checkpoint(); } }, "Auto Outfitting fleet plan");
            } catch (Throwable t) {
                // 0.5.60: no worker thread (out of native threads): plan on the game's thread from now on
                JAOCoop.enabled = false;
                Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't start the planning thread; planning on the game's thread", t);
            }
        }
        if (coop != null && !done) {
            coop.run(budgetMs);
            nanos += System.nanoTime() - t0;
            if (done) recordTimes();
            if (coop.error != null) {
                Throwable e = coop.error;
                coop = null;
                if (e instanceof RuntimeException) throw (RuntimeException) e;
                throw new RuntimeException(e);
            }
            // 0.5.60: the worker stopped without finishing (30 s with no turn, or cancelled): the stock is half handed out,
            // so the plan can't go on; it fails and Plan fleet starts over
            if (coop.done() && !done) {
                coop = null;
                throw new IllegalStateException("planning stopped before it finished (no turn for " + JAOCoop.IDLE_MS / 1000L + " s)");
            }
            return done;
        }
        if (coopStarted && coop == null && JAOCoop.enabled && !done) throw new IllegalStateException("planning stopped before it finished");
        while (!done && System.nanoTime() < end) advance();
        nanos += System.nanoTime() - t0;
        if (done) recordTimes();
        return done;
    }

    /** One ship planned, then the next (and the next pass after the last). */
    private void advance() {
        ShipPlan s = ships.get(index);
        planOne(s);
        // 0.5.72: work done for the time left and the learned rate (JAOPlanTimes)
        if (timed(s)) { s.passesRun++; workDone += s.work * JAOPlanTimes.kindsFactor(kinds); }
        if (++index >= ships.size()) {
            index = 0;
            pass++;
            if (pass >= PASSES || (pass > 1 && changedThisPass == 0)) done = true;
            changedThisPass = 0;
        }
    }

    /** Stops a plan running on its worker thread (its panel closed). */
    void cancel() {
        if (coop != null) coop.cancel();
    }

    private JAOCoop coop;
    private boolean coopStarted;

    String progress() {
        if (done) return "Planned " + ships.size() + " ships";
        return "Planning " + ships.get(index).name + " (" + (index + 1) + " of " + ships.size() + ", pass " + (pass + 1) + " of " + PASSES + "), "
                + timeLeft() + " left";
    }

    /** 0.5.85: s-mods on the plan's modules that the ship's modules don't have yet. */
    static int moduleNewSmods(ShipVariantAPI now, ShipVariantAPI plan) {
        int n = 0;
        try {
            for (String slot : plan.getStationModules().keySet()) {
                ShipVariantAPI mp = plan.getModuleVariant(slot), mn = now.getModuleVariant(slot);
                if (mp == null) continue;
                for (String id : mp.getSMods()) if (mn == null || !mn.getSMods().contains(id)) n++;
            }
        } catch (Throwable ignored) { }
        return n;
    }

    private void planOne(ShipPlan s) {
        // 0.5.60: a ship kept as it is, or one that failed with no plan (it keeps what it carries, once), isn't planned again
        if (s.locked || s.keep || (s.failed && s.plan == null)) return;
        if (s.civilian) { planCivilian(s); return; }
        ShipVariantAPI old = s.plan;
        List<Object> oldUsed = new ArrayList<>(s.used);
        if (old != null) { give(oldUsed); creditsLeft += JAOShops.cost(oldUsed); }
        JAOFleetMix others = mixWithout(s);
        PlanDelegate d = null;
        try {
            // the first pass fits from the ship as it is (hullmods and s-mods chosen), later ones re-pick weapons and
            // wings around the first pass's hullmods
            ShipVariantAPI v = null;
            JAOOptimizer o = null;
            // 0.5.57: shop items and s-mod changes stay inside the credit limit; a fit that would go over it is made
            // again from what the fleet owns
            // 0.5.132: a first-pass plan made a moment ago from the same ship, stock, captain, credits and settings is used again
            String keptKey = null;
            Kept kept = null;
            if (old == null) {
                try {
                    PlanDelegate kd = delegate(s.member, withoutTakenItems(s, hullmods));
                    kd.maxPrice = creditsLeft;
                    keptKey = keptKey(s, kd, others);
                    Kept k = keptLookup(s.name, s.member.getId(), keptKey, kd, pv -> score(pv, others, s.member));
                    if (k != null) {
                        kept = k;
                        d = kd;
                        v = k.plan.clone();
                        keptHits++;
                    }
                } catch (Throwable t) {
                    if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
                    Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't look up an earlier plan for " + s.name, t);
                    if (kept != null && d != null) give(d.used);
                    kept = null;
                    d = null;
                    keptKey = null;
                }
            }
            for (int attempt = 0; attempt < 2 && kept == null; attempt++) {
                if (d != null) { give(d.used); d = null; }
                v = (old == null ? variantOf.apply(s.member) : old).clone();
                d = delegate(s.member, withoutTakenItems(s, old == null ? hullmods : new ArrayList<>(v.getNonBuiltInHullmods())));
                d.noBuy = attempt > 0;
                // 8: shop items the credits left can't pay for aren't offered at all
                d.maxPrice = creditsLeft;
                o = new JAOOptimizer(plugin, v, d, JAOSettings.style, false, true);
                o.fullPlan = old == null;
                if (s.hauler) o.utilityOthers = utilityOthers(s);
                o.planSmods = old == null && smods;
                o.storyPoints = storyPoints;
                o.fleetMix = others;
                o.buying = buying && !d.noBuy;
                if (old == null && changeSmods && JAOFleetOptions.canChangeSmods(s.member)) {
                    o.changeSmods = true;
                    o.changePrice = JAOFleetOptions.changePrice(s.member.getHullSpec().getHullSize());
                    o.changeCredits = creditsLeft;
                }
                o.run();
                if (!o.buying || JAOShops.cost(d.used) + o.changeCost <= creditsLeft + 0.5) break;
            }
            // what the ship's hullmod scripts do to it when the game refreshes it: wings they place in empty bays join the
            // plan and their OP comes out of flux (JAOCompat); judged that way against the old plan too
            // 0.5.132: the plan as the fit left it (before the hullmod scripts settle it) is what the next run takes
            ShipVariantAPI asFitted = kept == null && keptKey != null && v.getStationModules().isEmpty() ? v.clone() : null;
            JAOCompat.Probe probe = JAOCompat.settle(v, capsFirst(v), s.member.getId());
            if (old != null) {
                // 0.5.136: an empty mount costs here what it costs in the search. Without it a later pass that couldn't pay for
                // a ship's bought guns took a fit with six small mounts empty (Optimize fleet 12/15, two Onslaughts)
                float rawNew = score(v, others, s.member), rawOld = score(old, others, s.member), eNew = emptyShare(v), eOld = emptyShare(old);
                float vNew = rawNew * (1f - JAOSearch.EMPTY_COST * eNew), vOld = rawOld * (1f - JAOSearch.EMPTY_COST * eOld);
                if (vNew <= vOld * (1f + KEEP) && available(oldUsed, d.used)) {
                    Global.getLogger(JAOFleetPlan.class).info(String.format(java.util.Locale.ROOT, "Auto Outfitting: %s keeps its earlier plan (new %.4g with %.0f%% of its mounts empty, earlier %.4g with %.0f%%)",
                            s.name, rawNew, eNew * 100f, rawOld, eOld * 100f));
                    if (s.failed) { s.failed = false; failed--; }
                    give(d.used);
                    take(oldUsed);
                    creditsLeft -= JAOShops.cost(oldUsed);
                    return;
                }
            }
            // everything that can fail first, then the plan is committed in one go
            List<JAOModel.W> ws = JAOFleetContext.weaponsOf(v);
            // new s-mods paid with story points: not on the ship now and not built in with credits (0.5.57)
            int newSmods = s.newSmods;
            if (old == null) {
                newSmods = 0;
                Set<String> had = variantOf.apply(s.member).getSMods();
                for (String id : v.getSMods()) if (!had.contains(id) && !(kept != null ? kept.smodsBought : o.smodsBought).contains(id)) newSmods++;
                // 0.5.85: the modules' new s-mods come out of the same story points
                newSmods += moduleNewSmods(variantOf.apply(s.member), v);
            }
            s.plan = v;
            s.used.clear();
            s.used.addAll(d.used);
            s.ws = ws;
            s.scripted.clear();
            s.scripted.addAll(probe.wings.keySet());
            try {
                notes(s, probe);
            } catch (Throwable t) {
                if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
                Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't write the notes for " + s.name + "'s plan", t);
            }
            s.buyCost = JAOShops.cost(d.used);
            creditsLeft -= s.buyCost;
            if (old == null) {
                double changeCost = kept != null ? kept.changeCost : o.changeCost;
                // 0.5.132: kept for the next run (not a ship with modules: its module variants are fitted in place by later passes)
                if (asFitted != null) {
                    try {
                        keptPut(keptOf(keptKey, s.member.getId(), asFitted, d.used, score(asFitted, others, s.member), o.smodPlan, o.smodsRemoved, o.smodsBought, o.changeNotes, o.changeCost));
                    } catch (Throwable t) {
                        if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
                        Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't keep " + s.name + "'s plan for the next run", t);
                    }
                }
                s.smods = kept != null ? kept.smodPlan : o.smodPlan;
                s.newSmods = newSmods;
                storyPoints -= newSmods;
                s.smodsRemoved.clear();
                s.smodsRemoved.addAll(kept != null ? kept.smodsRemoved : o.smodsRemoved);
                s.smodsBought.clear();
                s.smodsBought.addAll(kept != null ? kept.smodsBought : o.smodsBought);
                s.changeNotes.clear();
                s.changeNotes.addAll(kept != null ? kept.changeNotes : o.changeNotes);
                s.changeCost = changeCost;
                creditsLeft -= changeCost;
            }
            if (s.failed) { s.failed = false; failed--; }
            changedThisPass++;
        } catch (Throwable t) {
            if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
            // whatever the failed fit had taken goes back; the ship keeps its old plan, or (never planned) what it carries
            if (d != null) give(d.used);
            if (old != null) { take(oldUsed); creditsLeft -= JAOShops.cost(oldUsed); }
            else keepOwn(s.member);
            if (!s.failed) failed++;
            s.failed = true;
            Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't plan " + s.name, t);
        }
    }

    /**
     * A civilian ship's logistics fit (user 11/06: "it could automatically do the attuned drive field, surveying equipment,
     * salvage gantries"): the same campaign hullmods a single Optimal fit gives it, from bare, no weapons. With s-mods
     * asked for and the civilian s-mods setting on, keepers (cruisers, capitals, salvage rigs) build in the fleet-wide
     * ones (user 11/06, JAOOptimizer.FLEET_WIDE), out of the same story points as the warships. Takes nothing from the
     * stock (what it carries goes back into it for the warships) and is planned once.
     */
    private void planCivilian(ShipPlan s) {
        if (s.plan != null || s.failed) return;
        try {
            ShipVariantAPI v = variantOf.apply(s.member).clone();
            PlanDelegate d = delegate(s.member, hullmods);
            JAOOptimizer o = new JAOOptimizer(plugin, v, d, JAOSettings.style, false, true);
            o.logistics = true;
            o.utilityOthers = utilityOthers(s);
            o.planSmods = smods;
            o.storyPoints = storyPoints;
            o.run();
            int newSmods = Math.max(0, v.getSMods().size() - variantOf.apply(s.member).getSMods().size());
            // 0.5.102: settle first (it can fail the plan), then the story points are counted
            JAOCompat.Probe probe = JAOCompat.settle(v, true, s.member.getId());
            s.newSmods = newSmods;
            storyPoints -= newSmods;
            s.plan = v;
            s.used.clear();
            s.used.addAll(d.used);
            s.ws = new ArrayList<>();
            s.scripted.clear();
            s.scripted.addAll(probe.wings.keySet());
            changedThisPass++;
        } catch (Throwable t) {
            if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
            failed++;
            s.failed = true;
            keepOwn(s.member);
            Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't plan " + s.name + "'s logistics fit", t);
        }
    }

    /**
     * Where hullmod items (Fragment Fabricator, Shroud items ...) come from: fleet cargo and this market's storage (null:
     * cargo only, "Use storage here" off). Set by Optimize fleet.
     */
    MarketAPI itemMarket;
    private boolean itemMarketSet;

    void itemMarket(MarketAPI m) { itemMarket = m; itemMarketSet = true; }

    /** Hullmods that need an item, and the item each needs (type and id), worked out once. */
    private Map<String, String> itemOf;

    static String itemKey(com.fs.starfarer.api.campaign.CargoStackAPI req) {
        Object data = req.getData();
        if (data instanceof com.fs.starfarer.api.campaign.SpecialItemData) {
            com.fs.starfarer.api.campaign.SpecialItemData sd = (com.fs.starfarer.api.campaign.SpecialItemData) data;
            return req.getType() + ":" + sd.getId() + ":" + sd.getData();
        }
        return req.getType() + ":" + data;
    }

    /**
     * The hullmod list without the hullmods whose item every unit of is already planned for other ships (0.5.60: each ship
     * was checked against cargo and storage alone, so two ships planned the one Fragment Fabricator and the second got
     * Fragment Swarm for free). A hullmod the ship already has keeps its item.
     */
    private List<String> withoutTakenItems(ShipPlan self, List<String> mods) {
        try {
            if (itemOf == null) {
                itemOf = new HashMap<>();
                for (String id : hullmods) {
                    com.fs.starfarer.api.loading.HullModSpecAPI spec = Global.getSettings().getHullModSpec(id);
                    if (spec == null || spec.getEffect() == null) continue;
                    com.fs.starfarer.api.campaign.CargoStackAPI req = spec.getEffect().getRequiredItem();
                    if (req != null) itemOf.put(id, itemKey(req));
                }
            }
            if (itemOf.isEmpty()) return mods;
            ShipVariantAPI own = variantOf.apply(self.member);
            Map<String, Integer> taken = new HashMap<>();
            for (ShipPlan t : ships) {
                if (t == self || t.plan == null) continue;
                ShipVariantAPI had = variantOf.apply(t.member);
                for (String id : t.plan.getHullMods()) {
                    String item = itemOf.get(id);
                    if (item != null && !had.hasHullMod(id)) taken.merge(item, 1, Integer::sum);
                }
            }
            MarketAPI from = itemMarketSet ? itemMarket : market;
            List<String> out = new ArrayList<>();
            for (String id : mods) {
                String item = itemOf.get(id);
                if (item != null && !own.hasHullMod(id)) {
                    com.fs.starfarer.api.loading.HullModSpecAPI spec = Global.getSettings().getHullModSpec(id);
                    int have = com.fs.starfarer.api.impl.campaign.HullModItemManager.getInstance().getNumAvailable(spec.getEffect().getRequiredItem(), from);
                    if (have - taken.getOrDefault(item, 0) < 1) continue;
                }
                out.add(id);
            }
            return out;
        } catch (Throwable t) {
            if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
            Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't count hullmod items for " + self.name, t);
            return mods;
        }
    }

    /** Carriers, phase, support and missile ships keep capacitors and give up vents first (JAOOptimizer.settleOp). */
    private static boolean capsFirst(ShipVariantAPI v) {
        JAORole r = JAOOptimizer.roleOf(v.getHullSpec());
        return r == JAORole.CARRIER || r == JAORole.PHASE || r == JAORole.MISSILE_BOAT || r == JAORole.SUPPORT;
    }

    /**
     * The plan's notes: bays a bay rule leaves empty (a Guru with no plague LPCs in stock) and penalty hullmods the ship's
     * scripts would add (error, warning, malfunction or penalty markers).
     */
    /** 0.5.94: the Shrouded s-mods on a ship and its modules, by name with a count ("Shrouded Lens x11"), or "". */
    static String shroudedSmodsLeft(ShipVariantAPI v) {
        Map<String, Integer> n = new java.util.TreeMap<>();
        List<ShipVariantAPI> all = new ArrayList<>();
        all.add(v);
        for (String slot : v.getStationModules().keySet()) if (v.getModuleVariant(slot) != null) all.add(v.getModuleVariant(slot));
        for (ShipVariantAPI x : all) {
            for (String id : x.getSMods()) if (JAOOptimizer.shrouded(id)) n.merge(JAOSMods.name(id), 1, Integer::sum);
        }
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : n.entrySet()) out.add(e.getKey() + (e.getValue() > 1 ? " x" + e.getValue() : ""));
        return String.join(", ", out);
    }

    private static void notes(ShipPlan s, JAOCompat.Probe probe) {
        s.notes.clear();
        ShipVariantAPI v = s.plan;
        int builtIn = v.getHullSpec().getBuiltInWings() == null ? 0 : v.getHullSpec().getBuiltInWings().size();
        int empty = 0, bays = Global.getSettings().computeNumFighterBays(v);
        for (int i = builtIn; i < bays; i++) if (JAOFleetApply.wingAt(v, i) == null) empty++;
        String rule = empty > 0 ? JAOCompat.bayRule(v) : null;
        if (rule != null) s.notes.add(rule + "; none in stock, so " + empty + (empty == 1 ? " bay stays" : " bays stay") + " empty");
        List<String> bad = new ArrayList<>();
        for (String id : probe.added) {
            String n = (id + " " + JAOSMods.name(id)).toLowerCase(java.util.Locale.ROOT);
            if (n.contains("error") || n.contains("warning") || n.contains("malfunction") || n.contains("penalty")) bad.add(id);
        }
        if (!bad.isEmpty()) s.notes.add("its scripts add " + JAOCompat.names(bad));
        // 0.5.94: Shrouded s-mods the plan couldn't take off while Shrouded hullmods are off
        if (!JAOSettings.shroudedHullmods) {
            String left = shroudedSmodsLeft(v);
            if (!left.isEmpty()) s.notes.add("Shrouded s-mods stay on: " + left + ". Change s-mods with credits takes them off at your colony with working heavy industry");
        }
        if (!probe.added.isEmpty() || !probe.wings.isEmpty()) Global.getLogger(JAOFleetPlan.class).info("Auto Outfitting: " + s.name
                + " plan: scripts fill bays " + probe.wings + ", add hullmods " + probe.added + (probe.removed.isEmpty() ? "" : ", remove " + probe.removed)
                + (probe.over > 0 ? ", " + probe.over + " OP over (taken from flux)" : ""));
    }

    /**
     * A ship that couldn't be planned keeps what it carries: those items leave the shared stock. 0.5.60: all of them, even
     * when bigger ships planned earlier already took some: the last entry goes below 0 (owed), so no one picks it, and what
     * those ships give back when they're planned again pays it off.
     */
    private void keepOwn(FleetMemberAPI m) {
        Map<String, Integer> w = new java.util.TreeMap<>(), f = new java.util.TreeMap<>();
        try { addOwnGear(m, variantOf.apply(m), w, f); }
        catch (Throwable t) {
            // 0.5.129: said in the log (the ship's gear then stays in the shared stock, and mounts planned from it stay empty)
            Global.getLogger(JAOFleetPlan.class).warn("Auto Outfitting: couldn't take " + m.getShipName() + "'s own weapons and LPCs out of the plan's stock", t);
            return;
        }
        for (Map.Entry<String, Integer> e : w.entrySet()) {
            int n = e.getValue();
            AvailableWeapon last = null;
            for (AvailableWeapon a : weapons) {
                if (n <= 0) break;
                if (!(a instanceof PlanWeapon) || ((PlanWeapon) a).blueprint || ((PlanWeapon) a).sub != null || !a.getId().equals(e.getKey())) continue;
                int k = Math.min(n, Math.max(0, a.getQuantity()));
                a.setQuantity(a.getQuantity() - k);
                n -= k;
                last = a;
            }
            if (n > 0 && last != null) last.setQuantity(last.getQuantity() - n);
        }
        for (Map.Entry<String, Integer> e : f.entrySet()) {
            int n = e.getValue();
            AvailableFighter last = null;
            for (AvailableFighter a : fighters) {
                if (n <= 0) break;
                if (!(a instanceof PlanFighter) || ((PlanFighter) a).blueprint || ((PlanFighter) a).sub != null || !a.getId().equals(e.getKey())) continue;
                int k = Math.min(n, Math.max(0, a.getQuantity()));
                a.setQuantity(a.getQuantity() - k);
                n -= k;
                last = a;
            }
            if (n > 0 && last != null) last.setQuantity(last.getQuantity() - n);
        }
    }

    // ------------------------------------------------------------------ first-pass plans kept across runs (0.5.132)

    /** How long a first-pass plan is kept, and how many. */
    static final long KEPT_MS = 1_800_000L;
    static final int KEPT_MAX = 64;
    /** Plans used again in this run (the planning-time learning skips such a run). */
    int keptHits;

    static final class Kept {
        String key, memberId;
        long at = System.currentTimeMillis();
        ShipVariantAPI plan;
        /** kind (w or f), id, source, price of each item the plan took. */
        List<String[]> used;
        float score;
        JAOSMods.Plan smodPlan;
        List<String> smodsRemoved, smodsBought, changeNotes;
        double changeCost;
    }

    private static final Map<String, Kept> KEPT = new java.util.LinkedHashMap<>();

    /** Member id -> the key of its last kept plan, for the log line that names what changed. */
    private static final Map<String, String> LAST = new java.util.concurrent.ConcurrentHashMap<>();

    static synchronized void keptClear() { KEPT.clear(); LAST.clear(); }

    /** The label of the first line that differs between two keys; null when there is no earlier key or no difference. Pure. */
    static String keptDiff(String before, String now) {
        if (before == null || now == null) return null;
        String[] a = before.split("\n", -1), b = now.split("\n", -1);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            String x = i < a.length ? a[i] : "", y = i < b.length ? b[i] : "";
            if (x.equals(y)) continue;
            String line = y.isEmpty() ? x : y;
            int c = line.indexOf(':');
            return c > 0 ? line.substring(0, c) : "?";
        }
        return null;
    }

    static synchronized Kept keptGet(String key) {
        long now = System.currentTimeMillis();
        KEPT.values().removeIf(k -> now - k.at > KEPT_MS);
        return KEPT.get(key);
    }

    static synchronized void keptPut(Kept k) {
        // a plan with no score can't be checked at its next use
        if (k == null || k.key == null || !(k.score > 0f)) return;
        KEPT.remove(k.key);
        KEPT.put(k.key, k);
        if (k.memberId != null) { if (LAST.size() > 512) LAST.clear(); LAST.put(k.memberId, k.key); }
        while (KEPT.size() > KEPT_MAX) {
            java.util.Iterator<String> it = KEPT.keySet().iterator();
            it.next();
            it.remove();
        }
    }

    /**
     * The kept plan for this key, with its items taken from d's stock (d.used); null when the ship must be planned:
     * no plan under the key, a plan that scores differently now, or one whose items are not all in stock.
     */
    static Kept keptLookup(String name, String memberId, String key, PlanDelegate d, java.util.function.ToDoubleFunction<ShipVariantAPI> score) {
        if (key == null) return null;
        Kept k = keptGet(key);
        String again = null;
        if (k == null) again = keptDiff(LAST.get(memberId), key);
        else if (!same((float) score.applyAsDouble(k.plan), k.score)) { again = "score"; k = null; }
        else if (!takeKept(d, k.used)) { again = "an item of the plan is gone"; k = null; }
        if (again != null) Global.getLogger(JAOFleetPlan.class).info("Auto Outfitting: " + name + " is planned again (changed: " + again + ")");
        if (k != null) Global.getLogger(JAOFleetPlan.class).info("Auto Outfitting: " + name + ": the plan made " + (System.currentTimeMillis() - k.at) / 1000L + " s ago is used again");
        return k;
    }

    /** A first-pass plan as it is kept: the loadout as the fit left it, its items, its score and its s-mod records. */
    static Kept keptOf(String key, String memberId, ShipVariantAPI plan, List<Object> used, float score, JAOSMods.Plan smodPlan,
                       java.util.Collection<String> smodsRemoved, java.util.Collection<String> smodsBought, java.util.Collection<String> changeNotes, double changeCost) {
        Kept k = new Kept();
        k.key = key;
        k.memberId = memberId;
        k.plan = plan;
        k.used = usedSig(used);
        k.score = score;
        k.smodPlan = smodPlan;
        k.smodsRemoved = new ArrayList<>(smodsRemoved);
        k.smodsBought = new ArrayList<>(smodsBought);
        k.changeNotes = new ArrayList<>(changeNotes);
        k.changeCost = changeCost;
        return k;
    }

    /** Two scores of the same fit under the same conditions (relative difference under 1e-4). Pure. */
    static boolean same(float now, float then) {
        return now > 0f && then > 0f && Math.abs(now - then) <= 1e-4f * Math.max(now, then);
    }

    static String[] usedSig(String kind, String id, String source, float price) { return new String[]{kind, id, source, Float.toString(price)}; }

    static List<String[]> usedSig(List<Object> used) {
        List<String[]> out = new ArrayList<>();
        for (Object o : used) {
            if (o instanceof AvailableWeapon) out.add(usedSig("w", ((AvailableWeapon) o).getId(), JAOOptimizer.source(o), ((AvailableWeapon) o).getPrice()));
            else out.add(usedSig("f", ((AvailableFighter) o).getId(), JAOOptimizer.source(o), ((AvailableFighter) o).getPrice()));
        }
        return out;
    }

    /** Takes the kept plan's items from this run's stock (same id, source and price). False, with nothing taken, when one is missing. */
    private static boolean takeKept(PlanDelegate d, List<String[]> used) {
        List<AvailableWeapon> ws = d.getAvailableWeapons();
        List<AvailableFighter> fs = d.getAvailableFighters();
        for (String[] u : used) {
            Object found = null;
            if ("w".equals(u[0])) {
                for (AvailableWeapon w : ws) if (w.getQuantity() > 0 && w.getId().equals(u[1]) && Float.toString(w.getPrice()).equals(u[3]) && JAOOptimizer.source(w).equals(u[2])) { found = w; break; }
                if (found != null) ((AvailableWeapon) found).setQuantity(((AvailableWeapon) found).getQuantity() - 1);
            } else {
                for (AvailableFighter f : fs) if (f.getQuantity() > 0 && f.getId().equals(u[1]) && Float.toString(f.getPrice()).equals(u[3]) && JAOOptimizer.source(f).equals(u[2])) { found = f; break; }
                if (found != null) ((AvailableFighter) found).setQuantity(((AvailableFighter) found).getQuantity() - 1);
            }
            if (found == null) { give(d.used); d.used.clear(); return false; }
            d.used.add(found);
        }
        return true;
    }

    static String variantSig(ShipVariantAPI v) {
        StringBuilder k = new StringBuilder(512);
        k.append(v.getHullSpec().getHullId()).append(' ').append(new java.util.TreeSet<>(v.getHullMods())).append(new java.util.TreeSet<>(v.getSMods()))
                .append(new java.util.TreeSet<>(v.getSModdedBuiltIns())).append(new java.util.TreeSet<>(v.getPermaMods())).append(new java.util.TreeSet<>(v.getSuppressedMods()));
        Map<String, String> fitted = new java.util.TreeMap<>();
        for (String id : v.getFittedWeaponSlots()) fitted.put(id, v.getWeaponId(id));
        k.append(fitted).append(v.getWings()).append(' ').append(v.getNumFluxVents()).append('/').append(v.getNumFluxCapacitors());
        for (String slot : new java.util.TreeSet<>(v.getStationModules().keySet())) {
            ShipVariantAPI mv = v.getModuleVariant(slot);
            k.append(" [").append(slot).append(' ').append(mv == null ? "-" : variantSig(mv)).append(']');
        }
        return k.toString();
    }

    /**
     * Everything a first-pass plan of this ship reads, one labelled line each; null when it can't be listed. The score
     * check at a hit covers what the list could miss (a skill, an augment, an upgrade level or the fleet mix).
     */
    private String keptKey(ShipPlan s, PlanDelegate d, JAOFleetMix others) {
        try {
            FleetMemberAPI m = s.member;
            StringBuilder k = new StringBuilder(512);
            String ship = m.getId() + " " + variantSig(variantOf.apply(m));
            com.fs.starfarer.api.characters.PersonAPI cap = d.captainSet ? d.captain : m.getCaptain();
            k.append(d.captainSet).append(' ').append(cap == null ? "-" : cap.getId()).append(' ').append(JAOOptimizer.skillSig(cap == null ? null : cap.getStats()))
                    .append(" player ").append(JAOOptimizer.skillSig(Global.getSector().getPlayerStats())).append(' ').append(Global.getSector().getPlayerStats().getStoryPoints());
            String captain = k.toString();
            k.setLength(0);
            k.append(d.augments == null ? "-" : new java.util.TreeSet<>(d.augments).toString());
            if (JAOEsr.present()) { try { k.append(" on ").append(new java.util.TreeSet<>(JAOEsr.installed(m))).append(" quality ").append(JAOEsr.quality(m)); } catch (Throwable t) { return null; } }
            String augments = k.toString();
            k.setLength(0);
            k.append(storyPoints).append(' ').append(creditsLeft).append(' ').append(buying).append(' ').append(smods).append(' ').append(changeSmods)
                    .append(' ').append(changeSmods && JAOFleetOptions.canChangeSmods(m) ? JAOFleetOptions.changePrice(m.getHullSpec().getHullSize()) : -1f)
                    .append(' ').append(fit).append(' ').append(market == null ? "-" : market.getId()).append(' ').append(tradeMode)
                    .append(" waited ").append(JAOSMods.waitedDays(m.getId(), false));
            String run = k.toString();
            // the mod's own per-save options and records (Optimize fleet's boxes, locks, waits), whatever they are
            Map<String, String> own = new java.util.TreeMap<>();
            for (Map.Entry<String, Object> e : Global.getSector().getPersistentData().entrySet()) {
                // the ship's own wait is on the run line; the whole record changes when any ship starts or stops waiting
                if (e.getKey() != null && e.getKey().startsWith("jao_") && !JAOSMods.WAITS.equals(e.getKey())) own.put(e.getKey(), String.valueOf(e.getValue()));
            }
            return keptKeyOf(ship, d.hullmods, captain, augments, run, others.ships + " " + others.describe(), d.getAvailableWeapons(), d.getAvailableFighters(),
                    own, JAOSettings.loads + " " + JAOSettings.summary());
        } catch (Throwable t) {
            if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
            return null;
        }
    }

    /** The key's lines from what keptKey read. No game calls beyond the stock entries' own getters. */
    static String keptKeyOf(String ship, java.util.Collection<String> hullmodsOffered, String captain, String augments, String run, String fleet,
                            List<AvailableWeapon> weapons, List<AvailableFighter> fighters, Map<String, String> saveOptions, String settings) {
        StringBuilder k = new StringBuilder(8192);
        k.append("ship: ").append(ship).append('\n');
        k.append("hullmods offered: ").append(new java.util.TreeSet<>(hullmodsOffered)).append('\n');
        k.append("captain: ").append(captain).append('\n');
        k.append("augments: ").append(augments).append('\n');
        k.append("run: ").append(run).append('\n');
        k.append("fleet: ").append(fleet).append('\n');
        List<String> pool = new ArrayList<>();
        for (AvailableWeapon w : weapons) if (w.getQuantity() > 0) pool.add(w.getId() + "@" + w.getPrice() + "/" + JAOOptimizer.source(w) + " x" + w.getQuantity());
        java.util.Collections.sort(pool);
        k.append("weapon stock: ").append(pool).append('\n');
        pool.clear();
        for (AvailableFighter f : fighters) if (f.getQuantity() > 0) pool.add(f.getId() + "@" + f.getPrice() + "/" + JAOOptimizer.source(f) + " x" + f.getQuantity());
        java.util.Collections.sort(pool);
        k.append("wing stock: ").append(pool).append('\n');
        k.append("save options: ").append(new java.util.TreeMap<>(saveOptions)).append('\n');
        k.append("settings: ").append(settings).append('\n');
        return k.toString();
    }

    private float score(ShipVariantAPI v, JAOFleetMix others, FleetMemberAPI member) {
        JAOOptimizer o = new JAOOptimizer(plugin, v.clone(), delegate(member, new ArrayList<>()), JAOSettings.style, false, true);
        o.fleetMix = others;
        return o.scoreAsIs();
    }

    /** 0.5.136: size-weighted share of a fit's open mounts and bays with nothing in them (JAOSearch.emptyShare counts the search's slots). */
    static float emptyShare(ShipVariantAPI v) {
        float all = 0f, empty = 0f;
        try {
            for (com.fs.starfarer.api.loading.WeaponSlotAPI s : v.getHullSpec().getAllWeaponSlotsCopy()) {
                if (!JAOOptimizer.mountable(s)) continue;
                int sz = s.getSlotSize().ordinal();
                float w = sz == 0 ? 1f : sz == 1 ? 2f : 4f;
                all += w;
                if (v.getWeaponId(s.getId()) == null) empty += w;
            }
            int bays = v.getHullSpec().getFighterBays();
            for (int b = 0; b < bays; b++) {
                all += 4f;
                String id = v.getWingId(b);
                if (id == null || id.isEmpty()) empty += 4f;
            }
        } catch (Throwable t) {
            return 0f;
        }
        return all <= 0f ? 0f : empty / all;
    }

    private JAOFleetMix mixWithout(ShipPlan except) {
        JAOFleetMix mix = new JAOFleetMix();
        // 0.5.102: civilian logistics plans aren't combat ships (they counted toward the mix's minimum of 3 ships)
        for (ShipPlan s : ships) if (s != except && s.plan != null && !s.civilian) mix.addShip(s.ws);
        return mix;
    }

    /** The whole plan's mix (the fleet after it). */
    JAOFleetMix mix() { return mixWithout(null); }

    private PlanDelegate delegate(FleetMemberAPI member, List<String> mods) {
        PlanDelegate d = new PlanDelegate(weapons, fighters, member, mods);
        d.campaign = fit;
        d.market = market;
        d.tradeMode = tradeMode;
        if (captains.containsKey(member.getId())) { d.captainSet = true; d.captain = captains.get(member.getId()); }
        if (augmentPlan.containsKey(member.getId())) d.augments = augmentPlan.get(member.getId());
        return d;
    }

    /** The ship's build score as it is now holding these ESR augments, for augment placement (0.5.52). */
    float scoreWithAugments(FleetMemberAPI m, java.util.Set<String> augments) {
        PlanDelegate d = delegate(m, new ArrayList<>());
        d.augments = augments;
        return new JAOOptimizer(plugin, variantOf.apply(m).clone(), d, JAOSettings.style, false, true).scoreAsIs();
    }

    /** The planned ship's build score at these ESR upgrade levels (id -> level), for buying levels (0.5.114). */
    float scoreWithUpgrades(ShipPlan s, Map<String, Integer> levels, float quality) {
        PlanDelegate d = delegate(s.member, new ArrayList<>());
        d.upgrades = levels;
        d.upgradeQuality = quality;
        ShipVariantAPI v = s.plan != null ? s.plan : variantOf.apply(s.member);
        return new JAOOptimizer(plugin, v.clone(), d, JAOSettings.style, false, true).scoreAsIs();
    }

    /** The build score of a given variant of this ship (0.5.76: d-mod repairs score each d-mod's removal). */
    float scoreVariant(FleetMemberAPI m, ShipVariantAPI v) {
        return new JAOOptimizer(plugin, v.clone(), delegate(m, new ArrayList<>()), JAOSettings.style, false, true).scoreAsIs();
    }

    /** The ship's build score as it is now under this captain (null: none), for officer placement (0.5.39). */
    float scoreWithCaptain(FleetMemberAPI m, com.fs.starfarer.api.characters.PersonAPI c) {
        PlanDelegate d = delegate(m, new ArrayList<>());
        d.captainSet = true;
        d.captain = c;
        return new JAOOptimizer(plugin, variantOf.apply(m).clone(), d, JAOSettings.style, false, true).scoreAsIs();
    }

    /** The build score of this loadout under this captain with skills they don't have yet (0.5.138, JAOSpecialists). */
    float scoreWithSkills(FleetMemberAPI m, ShipVariantAPI v, com.fs.starfarer.api.characters.PersonAPI c, List<com.fs.starfarer.api.characters.SkillSpecAPI> extra) {
        PlanDelegate d = delegate(m, new ArrayList<>());
        d.captainSet = true;
        d.captain = c;
        d.extraSkills = extra;
        return new JAOOptimizer(plugin, v.clone(), d, JAOSettings.style, false, true).scoreAsIs();
    }

    /** The captain this ship is planned under: the one the placement gives it, else its own (0.5.138). */
    com.fs.starfarer.api.characters.PersonAPI captainOf(FleetMemberAPI m) {
        return captains.containsKey(m.getId()) ? captains.get(m.getId()) : m.getCaptain();
    }

    /** A build score and the ship it was read from (0.5.137). */
    static final class CoreScore {
        final float score;
        final JAOModel.Ship ship;

        CoreScore(float score, JAOModel.Ship ship) { this.score = score; this.ship = ship; }
    }

    /** scoreWithCaptain with the scored ship, for AI core placement (0.5.137). */
    CoreScore scoreWithCore(FleetMemberAPI m, com.fs.starfarer.api.characters.PersonAPI c) {
        PlanDelegate d = delegate(m, new ArrayList<>());
        d.captainSet = true;
        d.captain = c;
        JAOOptimizer o = new JAOOptimizer(plugin, variantOf.apply(m).clone(), d, JAOSettings.style, false, true);
        o.keepScored = true;
        float score = o.scoreAsIs();
        return new CoreScore(score, o.scored);
    }

    /**
     * Whether every entry in used is in stock once the units in back are returned (0.5.60: an old plan whose items a
     * failed ship kept isn't taken again).
     */
    static boolean available(List<Object> used, List<Object> back) {
        Map<Object, Integer> need = new java.util.IdentityHashMap<>();
        for (Object o : used) need.merge(o, 1, Integer::sum);
        for (Object o : back) if (need.containsKey(o)) need.merge(o, -1, Integer::sum);
        for (Map.Entry<Object, Integer> e : need.entrySet()) {
            Object o = e.getKey();
            int q = o instanceof AvailableWeapon ? ((AvailableWeapon) o).getQuantity() : ((AvailableFighter) o).getQuantity();
            if (e.getValue() > q) return false;
        }
        return true;
    }

    private static void give(List<Object> used) {
        for (Object o : used) {
            if (o instanceof AvailableWeapon) ((AvailableWeapon) o).setQuantity(((AvailableWeapon) o).getQuantity() + 1);
            else ((AvailableFighter) o).setQuantity(((AvailableFighter) o).getQuantity() + 1);
        }
    }

    private static void take(List<Object> used) {
        for (Object o : used) {
            if (o instanceof AvailableWeapon) ((AvailableWeapon) o).setQuantity(((AvailableWeapon) o).getQuantity() - 1);
            else ((AvailableFighter) o).setQuantity(((AvailableFighter) o).getQuantity() - 1);
        }
    }

    // ------------------------------------------------------------------ stock entries and the planning delegate

    static final class PlanWeapon implements AvailableWeapon {
        final WeaponSpecAPI spec;
        final float price;
        final boolean blueprint;
        int qty;
        /** The shop it's bought from (Optimize fleet, 0.5.57); null for owned stock and blueprints. */
        SubmarketAPI sub;

        PlanWeapon(WeaponSpecAPI spec, float price, int qty, boolean blueprint) { this.spec = spec; this.price = price; this.qty = qty; this.blueprint = blueprint; }
        public String getId() { return spec.getWeaponId(); }
        public WeaponSpecAPI getSpec() { return spec; }
        public float getPrice() { return price; }
        public CargoAPI getSource() { return null; }
        public SubmarketAPI getSubmarket() { return sub; }
        public int getQuantity() { return qty; }
        public void setQuantity(int quantity) { qty = quantity; }
        public float getOPCost(MutableCharacterStatsAPI stats, MutableShipStatsAPI shipStats) { return spec.getOrdnancePointCost(stats, shipStats); }
    }

    static final class PlanFighter implements AvailableFighter {
        final FighterWingSpecAPI spec;
        final float price;
        final boolean blueprint;
        int qty;
        /** The shop it's bought from (Optimize fleet, 0.5.57); null for owned stock and blueprints. */
        SubmarketAPI sub;

        PlanFighter(FighterWingSpecAPI spec, float price, int qty, boolean blueprint) { this.spec = spec; this.price = price; this.qty = qty; this.blueprint = blueprint; }
        public String getId() { return spec.getId(); }
        public FighterWingSpecAPI getWingSpec() { return spec; }
        public float getPrice() { return price; }
        public CargoAPI getSource() { return null; }
        public SubmarketAPI getSubmarket() { return sub; }
        public int getQuantity() { return qty; }
        public void setQuantity(int quantity) { qty = quantity; }
    }

    /**
     * Writes fits into a copy of the variant and remembers which stock entries they used. With campaign set (Optimize
     * fleet), hullmods follow the refit rules where you are: the ones that need a spaceport only when docked at one.
     */
    static final class PlanDelegate implements AutofitPluginDelegate {
        final List<AvailableWeapon> weapons;
        final List<AvailableFighter> fighters;
        final FleetMemberAPI member;
        final List<String> hullmods;
        final List<Object> used = new ArrayList<>();
        boolean campaign;
        /** Leave shop entries out (0.5.57: the fit went over the credit limit), and those priced over maxPrice. */
        boolean noBuy;
        double maxPrice = Double.MAX_VALUE;
        MarketAPI market;
        CampaignUIAPI.CoreUITradeMode tradeMode = CampaignUIAPI.CoreUITradeMode.NONE;
        /** Officer placement (0.5.39): plan the ship under this captain (null: none) instead of its own. */
        boolean captainSet;
        /** ESR augment placement (0.5.52): plan the ship holding these augments (null: what it holds). */
        java.util.Set<String> augments;
        /** ESR upgrade levels (0.5.114): plan the ship at these levels, id -> level (null: its own). */
        Map<String, Integer> upgrades;
        /** ESR hull quality (0.5.116): plan the ship at this quality (0: its own). */
        float upgradeQuality;
        com.fs.starfarer.api.characters.PersonAPI captain;
        /** 0.5.138: skills the captain is scored with on top of their own. */
        List<com.fs.starfarer.api.characters.SkillSpecAPI> extraSkills;

        PlanDelegate(List<AvailableWeapon> weapons, List<AvailableFighter> fighters, FleetMemberAPI member, List<String> hullmods) {
            this.weapons = weapons; this.fighters = fighters; this.member = member; this.hullmods = hullmods;
        }

        public void fitFighterInSlot(int index, AvailableFighter fighter, ShipVariantAPI variant) {
            fighter.setQuantity(fighter.getQuantity() - 1);
            variant.setWingId(index, fighter.getId());
            used.add(fighter);
        }
        public void clearFighterSlot(int index, ShipVariantAPI variant) { variant.setWingId(index, null); }
        public void fitWeaponInSlot(WeaponSlotAPI slot, AvailableWeapon weapon, ShipVariantAPI variant) {
            weapon.setQuantity(weapon.getQuantity() - 1);
            variant.addWeapon(slot.getId(), weapon.getId());
            used.add(weapon);
        }
        public void clearWeaponSlot(WeaponSlotAPI slot, ShipVariantAPI variant) { variant.clearSlot(slot.getId()); }
        public List<AvailableWeapon> getAvailableWeapons() {
            List<AvailableWeapon> out = new ArrayList<>();
            for (AvailableWeapon w : weapons) if (w.getSubmarket() == null || (!noBuy && w.getPrice() <= maxPrice)) out.add(w);
            return out;
        }
        public List<AvailableFighter> getAvailableFighters() {
            List<AvailableFighter> out = new ArrayList<>();
            for (AvailableFighter f : fighters) if (f.getSubmarket() == null || (!noBuy && f.getPrice() <= maxPrice)) out.add(f);
            return out;
        }
        public boolean isPriority(WeaponSpecAPI weapon) { return false; }
        public boolean isPriority(FighterWingSpecAPI wing) { return false; }
        public List<String> getAvailableHullmods() { return new ArrayList<>(hullmods); }
        public void syncUIWithVariant(ShipVariantAPI variant) { }
        public ShipAPI getShip() { return null; }
        public FactionAPI getFaction() { return Global.getSector().getPlayerFaction(); }
        public boolean isAllowSlightRandomization() { return false; }
        public boolean isPlayerCampaignRefit() { return campaign; }
        public boolean canAddRemoveHullmodInPlayerCampaignRefit(String modId) {
            if (!campaign) return true;
            HullModSpecAPI spec = Global.getSettings().getHullModSpec(modId);
            if (spec == null || spec.getEffect() == null) return true;
            try { return spec.getEffect().canBeAddedOrRemovedNow(null, market, tradeMode); } catch (Throwable t) { return false; }
        }
        public MarketAPI getMarket() { return market; }
        public FleetMemberAPI getFleetMember() { return member; }
    }

    /** Stock entries from id -> count maps (owned, price 0), in id order. */
    static void owned(Map<String, Integer> w, Map<String, Integer> f, List<AvailableWeapon> weapons, List<AvailableFighter> fighters) {
        for (Map.Entry<String, Integer> e : new java.util.TreeMap<>(w).entrySet()) {
            WeaponSpecAPI spec = weaponSpec(e.getKey());
            if (spec != null && e.getValue() > 0) weapons.add(new PlanWeapon(spec, 0f, e.getValue(), false));
        }
        for (Map.Entry<String, Integer> e : new java.util.TreeMap<>(f).entrySet()) {
            FighterWingSpecAPI spec = wingSpec(e.getKey());
            if (spec != null && e.getValue() > 0) fighters.add(new PlanFighter(spec, 0f, e.getValue(), false));
        }
    }

    /**
     * The weapons and wings a ship (or module) carries that a refit could take off: not built-in or mod-owned ones, and
     * not wings only scripts place (JAOCompat.boundWing: they stay in their bay).
     */
    static void addMounted(ShipVariantAPI v, Map<String, Integer> w, Map<String, Integer> f) {
        java.util.Set<String> skip = JAORatings.skipSlots(v.getHullSpec().getHullId(), v.getHullSpec().getBaseHullId());
        for (String slot : v.getFittedWeaponSlots()) {
            WeaponSlotAPI s = v.getSlot(slot);
            if (s == null || !JAOOptimizer.mountable(s) || skip.contains(slot) || v.getWeaponId(slot) == null) continue;
            w.merge(v.getWeaponId(slot), 1, Integer::sum);
        }
        int builtIn = v.getHullSpec().getBuiltInWings() == null ? 0 : v.getHullSpec().getBuiltInWings().size();
        int bays = Global.getSettings().computeNumFighterBays(v);
        for (int i = builtIn; i < bays; i++) {
            String id = JAOFleetApply.wingAt(v, i);   // an empty bay reads "" in getWings()
            if (id != null && !JAOCompat.boundWing(id)) f.merge(id, 1, Integer::sum);
        }
    }

    /**
     * 0.5.107: a planned ship's gear as Optimize fleet counts it in the stock: a civilian logistics plan never fits its
     * modules (0.5.105), so their gear is not counted (the stock, keepOwn and the reverse engineering keep list agree).
     */
    static void addOwnGear(FleetMemberAPI m, ShipVariantAPI v, Map<String, Integer> w, Map<String, Integer> f) {
        if (JAOSettings.civilianLogistics && m != null && m.getHullSpec() != null && JAOOptimizer.civilian(m.getHullSpec())) addMounted(v, w, f);
        else addMountedWithModules(v, w, f);
    }

    static void addMountedWithModules(ShipVariantAPI v, Map<String, Integer> w, Map<String, Integer> f) {
        addMounted(v, w, f);
        for (String slot : v.getStationModules().keySet()) {
            ShipVariantAPI mv = v.getModuleVariant(slot);
            // 0.5.102: a no_autofit module keeps its weapons; they aren't stock for other ships
            if (mv != null && !JAOOptimizer.noAutofit(mv)) addMounted(mv, w, f);
        }
    }

    static void addCargo(CargoAPI c, Map<String, Integer> w, Map<String, Integer> f) {
        for (CargoAPI.CargoItemQuantity<String> q : c.getWeapons()) w.merge(q.getItem(), q.getCount(), Integer::sum);
        for (CargoAPI.CargoItemQuantity<String> q : c.getFighters()) f.merge(q.getItem(), q.getCount(), Integer::sum);
    }

    static WeaponSpecAPI weaponSpec(String id) {
        try { return Global.getSettings().getWeaponSpec(id); } catch (Throwable t) { return null; }
    }

    static FighterWingSpecAPI wingSpec(String id) {
        try { return Global.getSettings().getFighterWingSpec(id); } catch (Throwable t) { return null; }
    }

    /** Civilian hulls that get the logistics fit (setting on), not fighter wings. */
    static List<FleetMemberAPI> civilianShips(List<FleetMemberAPI> members) {
        List<FleetMemberAPI> out = new ArrayList<>();
        if (!JAOSettings.civilianLogistics) return out;
        for (FleetMemberAPI m : members) {
            if (m.isFighterWing() || m.getVariant() == null || m.getHullSpec() == null) continue;
            if (JAOOptimizer.civilian(m.getHullSpec())) out.add(m);
        }
        return out;
    }

    /** The combat ships a plan covers: not fighter wings, not civilian hulls with the logistics fit on. */
    static List<FleetMemberAPI> combatShips(List<FleetMemberAPI> members, int[] civilian) {
        List<FleetMemberAPI> out = new ArrayList<>();
        for (FleetMemberAPI m : members) {
            if (m.isFighterWing() || m.getVariant() == null || m.getHullSpec() == null) continue;
            if (JAOSettings.civilianLogistics && JAOOptimizer.civilian(m.getHullSpec())) { if (civilian != null) civilian[0]++; continue; }
            out.add(m);
        }
        return out;
    }
}
