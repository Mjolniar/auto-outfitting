package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.AICoreOfficerPlugin;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CargoStackAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.skills.AutomatedShips;
import com.fs.starfarer.api.impl.campaign.skills.BaseSkillEffectDescription;
import com.fs.starfarer.api.impl.hullmods.Automated;
import com.fs.starfarer.api.util.Misc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/**
 * AI core placement on automated ships for Optimize fleet (0.5.137, user 12/16: "optimizing AI core placement within
 * automated ships, considering automated ship budget, abilities, score, the works", "Modded cores included", "This needs
 * to read what the max value is"; "Place AI cores" in the panel, per save, on by default).
 *  - Cores: what the game's captain picker offers (every commodity in fleet cargo, and in this market's storage when it is
 *    used, that a mod or the game has an officer plugin for), and the cores on the fleet's automated ships. A core the
 *    player integrated (Misc.isUnremovable) stays, and so does everything on a locked or hired ship.
 *  - Each core on each ship is worth the share of the ship's build score it adds (its skills, its personality; the model
 *    the fits use) times the hull's deployment points, as officers are.
 *  - Points: a ship's deployment points x the core's $autoPointsMult, plus its $autoPointsValue, as
 *    BaseSkillEffectDescription.getAutomatedPoints counts them. The limit is AUTOMATED_POINTS_THRESHOLD, read when the
 *    plan starts (120 in the game; Easy Sector and others change it). Above it the Automated Ships skill gives every
 *    automated ship 100% x limit / points of its combat readiness, so each placement is judged by the whole fleet's score
 *    at the readiness it leaves (JAOModel.crStart), and readiness under the ship's 50% line costs extra.
 *  - Ships tagged no_auto_penalty take no points and lose no readiness.
 *  - The plan fits every ship under its new core (JAOFleetPlan.captains); Apply moves the cores before the refit.
 */
final class JAOCores {
    /** Sector persistent data key of the "Place AI cores" box (per save; on by default). */
    static final String PLACE = "jao_placeCores";
    /** A core already on a ship counts this share of its gain more there. */
    static final float STAY = 0.08f;
    /** The least share of a ship's build score a core must add. */
    static final float MIN_GAIN = 0.004f;
    /** Score lost per point of readiness (0 to 1) under the ship's degrade line, and what is left of it at no readiness. */
    static final float LOW_CR = 3f, NO_CR = 0.02f;
    /** Point limits from here up are no limit (Easy Sector's "no limit" is 1,000,000). */
    static final float NO_LIMIT = 100000f;

    static boolean place() {
        try { return !Boolean.FALSE.equals(Global.getSector().getPersistentData().get(PLACE)); } catch (Throwable t) { return true; }
    }

    static void setPlace(boolean on) {
        try { Global.getSector().getPersistentData().put(PLACE, on); } catch (Throwable ignored) { }
    }

    /** One kind of core: the same id, skills and personality. mounted: the ones on ships now; free: in cargo and storage. */
    static final class Core {
        final String id, name;
        final PersonAPI sample;
        final List<PersonAPI> mounted = new ArrayList<>();
        int free;
        boolean sampleUsed;

        Core(String id, String name, PersonAPI sample) { this.id = id; this.name = name; this.sample = sample; }
        int count() { return mounted.size() + free; }
    }

    final JAOFleetPlan fleet;
    final CargoAPI cargo, storage;
    /** Ships that take a core, then (from index movable on) the other automated ships, which only count. */
    final List<FleetMemberAPI> ships = new ArrayList<>();
    final List<Boolean> civilian = new ArrayList<>();
    int movable;
    final List<Core> cores = new ArrayList<>();
    /** The limit, and the most readiness the skill gives (percent), when the plan started. */
    final float limit, maxBonus;
    /** Points now by the game's count, and after the placement. */
    int pointsNow, pointsAfter;
    /** The skill's readiness bonus (percent) now and after. */
    int bonusNow, bonusAfter;
    /** The skill is there, or every automated ship does without it. */
    boolean skill;
    private final JAOFleetPlan.CoreScore[][] cell;
    private final int[] now;
    private int next;
    private Solver solver;
    private long startNanos;
    boolean done;
    /** Member id -> new captain (null: none), only where it changes. */
    final Map<String, PersonAPI> captains = new LinkedHashMap<>();
    final List<String> moves = new ArrayList<>(), unused = new ArrayList<>();

    JAOCores(JAOFleetPlan fleet, CargoAPI cargo, CargoAPI storage) {
        this.fleet = fleet;
        this.cargo = cargo;
        this.storage = storage;
        limit = BaseSkillEffectDescription.AUTOMATED_POINTS_THRESHOLD;
        maxBonus = AutomatedShips.MAX_CR_BONUS;
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        skill = Global.getSector().getPlayerStats().getSkillLevel("automated_ships") > 0f;
        Map<String, JAOFleetPlan.ShipPlan> planned = new LinkedHashMap<>();
        for (JAOFleetPlan.ShipPlan s : fleet.ships) planned.put(s.member.getId(), s);
        List<FleetMemberAPI> fixed = new ArrayList<>();
        List<PersonAPI> mounted = new ArrayList<>();
        for (FleetMemberAPI m : pf.getFleetData().getMembersListCopy()) {
            if (m.isFighterWing() || !automated(m)) continue;
            JAOFleetPlan.ShipPlan s = planned.get(m.getId());
            boolean locked = JAOLocks.locked(m) || (s != null && (s.locked || s.hired)) || JAOOptimizer.hired(m);
            PersonAPI c = m.getCaptain();
            boolean empty = c == null || c.isDefault(), core = !empty && movable(c);
            if (!locked && core) mounted.add(c);
            if (m.isMothballed()) continue;
            if (s == null || locked || m.isFlagship() || !(empty || core) || (!skill && !noPenalty(m))) { fixed.add(m); continue; }
            ships.add(m);
            civilian.add(s.support());
        }
        movable = ships.size();
        for (FleetMemberAPI m : fixed) {
            ships.add(m);
            JAOFleetPlan.ShipPlan s = planned.get(m.getId());
            civilian.add(s == null || s.support());
        }
        if (movable > 0) read(mounted);
        pointsNow = Math.round(BaseSkillEffectDescription.getAutomatedPoints(pf.getFleetData(), Global.getSector().getPlayerStats()));
        pointsAfter = pointsNow;
        bonusNow = bonusAfter = skill ? bonus(pointsNow, limit, maxBonus) : 0;
        now = new int[movable];
        cell = new JAOFleetPlan.CoreScore[ships.size()][cores.size() + 1];
        for (int s = 0; s < movable; s++) now[s] = 1 + coreOf(ships.get(s).getCaptain());
        done = movable == 0 || cores.isEmpty();
        if (!done && JAOSettled.same(JAOSettled.CORES, state())) {
            done = true;
            for (Core c : cores) {
                int free = c.count();
                for (int s = 0; s < movable; s++) if (now[s] > 0 && cores.get(now[s] - 1) == c) free--;
                if (free > 0) unused.add((free > 1 ? free + " " : "") + c.name);
            }
            Global.getLogger(JAOCores.class).info("Auto Outfitting: AI core placement: the same ships, cores and point limit as after the last Apply; nothing moves");
        }
    }

    /** The automated ships, the cores and the point limit as they are now. */
    private String state() {
        List<String> l = new ArrayList<>();
        Map<String, Integer> all = new TreeMap<>();
        for (FleetMemberAPI m : JAOSettled.inFleet(ships)) {
            PersonAPI p = captainNow(m);
            l.add(JAOSettled.ship(m, JAOSettled.person(p)));
            if (p != null && p.getAICoreId() != null) all.merge(p.getAICoreId(), 1, Integer::sum);
        }
        // the cores there are to place: each kind's item in cargo and storage, and the ones aboard
        Map<String, Integer> items = new TreeMap<>();
        count(cargo, items);
        count(storage, items);
        for (Map.Entry<String, Integer> e : items.entrySet()) if (plugin(e.getKey()) != null) all.merge(e.getKey(), e.getValue(), Integer::sum);
        l.add("cores " + all + " limit " + Math.round(BaseSkillEffectDescription.AUTOMATED_POINTS_THRESHOLD));
        return JAOSettled.state(l);
    }

    /** After Apply: the next run moves nothing while this stays the same. */
    void settle() { JAOSettled.keep(JAOSettled.CORES, state()); }

    /** The box shows: an automated ship in the fleet. */
    static boolean shown() {
        try {
            for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) if (!m.isFighterWing() && !m.isMothballed() && automated(m)) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    /** The panel's line about the points: the limit as it is in the game now. */
    static String limitText() {
        float max = BaseSkillEffectDescription.AUTOMATED_POINTS_THRESHOLD;
        if (Global.getSector().getPlayerStats().getSkillLevel("automated_ships") <= 0f)
            return "You don't have the Automated Ships skill, so only the ships that work without it get cores.";
        if (max >= NO_LIMIT) return "There's no limit on automated ship points in your game right now, so every ship can have the best core you've got.";
        return "The limit on automated ship points in your game is " + Math.round(max) + " right now, and the plan only goes over it when that's worth the combat readiness every automated ship loses.";
    }

    /** The plan's line about the points. */
    String pointsText() {
        if (!skill) return "Automated ship points: " + pointsAfter + ". You don't have the Automated Ships skill, so only the ships that work without it get cores.";
        String p = pointsNow == pointsAfter ? "Automated ship points stay at " + pointsAfter : "Automated ship points go from " + pointsNow + " to " + pointsAfter;
        if (limit >= NO_LIMIT) return p + ", and there's no limit on them right now.";
        return p + ", and the limit is " + Math.round(limit) + ". "
                + (bonusAfter >= Math.round(maxBonus) ? "Every automated ship keeps its full combat readiness."
                : "That's over it, so the skill gives back " + bonusAfter + " percent combat readiness out of " + Math.round(maxBonus) + ".");
    }

    /** Ship and core pairs a plan scores, about, for the time estimate. */
    static int estimateCells(CargoAPI storage) {
        if (!place()) return 0;
        int n = 0;
        Set<String> kinds = new HashSet<>();
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        for (FleetMemberAPI m : pf.getFleetData().getMembersListCopy()) {
            if (m.isFighterWing() || m.isMothballed() || !automated(m)) continue;
            if (!JAOLocks.locked(m)) n++;
            if (movable(m.getCaptain())) kinds.add(m.getCaptain().getAICoreId());
        }
        if (n == 0) return 0;
        Map<String, Integer> items = new TreeMap<>();
        count(pf.getCargo(), items);
        count(storage, items);
        for (String id : items.keySet()) if (plugin(id) != null) kinds.add(id);
        return kinds.isEmpty() ? 0 : n * (kinds.size() + 1);
    }

    /** True when there are automated ships that can take a core and cores to place. */
    boolean any() { return movable > 0 && !cores.isEmpty(); }

    /** The ship takes AI cores: automated, and not one a mod has converted for a human captain (jao_rules crewed_conversion). */
    static boolean automated(FleetMemberAPI m) {
        return Misc.isAutomated(m) && !converted(m.getVariant());
    }

    static boolean converted(ShipVariantAPI v) {
        if (v == null) return false;
        for (String h : v.getHullMods()) if (JAORatings.ruleMatches("crewed_conversion", h)) return true;
        return false;
    }

    static boolean noPenalty(FleetMemberAPI m) {
        try { return Automated.isAutomatedNoPenalty(m); } catch (Throwable t) { return false; }
    }

    /** A core the placement may take off its ship: not integrated, not set by a script, and one the game can hand back as an item. */
    static boolean movable(PersonAPI p) {
        if (p == null || p.isDefault() || p.isPlayer() || !p.isAICore() || Misc.isUnremovable(p)) return false;
        String id = p.getAICoreId();
        return id != null && !JAORatings.ruleMatches("core_manual", id) && spec(id) && plugin(id) != null;
    }

    private static boolean spec(String id) {
        try { return Global.getSettings().getCommoditySpec(id) != null; } catch (Throwable t) { return false; }
    }

    static AICoreOfficerPlugin plugin(String id) {
        try { return Misc.getAICoreOfficerPlugin(id); } catch (Throwable t) { return null; }
    }

    private static String signature(PersonAPI p) {
        String who = "-";
        try { who = p.getPersonalityAPI().getId(); } catch (Throwable ignored) { }
        return p.getAICoreId() + "|" + JAOOptimizer.skillSig(p.getStats()) + "|" + who;
    }

    /** The cores: one Core for each kind on the ships, in cargo and in storage. */
    private void read(List<PersonAPI> mounted) {
        Map<String, Core> bySig = new LinkedHashMap<>();
        Set<String> onShips = new HashSet<>();
        for (PersonAPI p : mounted) {
            onShips.add(p.getAICoreId());
            bySig.computeIfAbsent(signature(p), k -> new Core(p.getAICoreId(), coreName(p.getAICoreId()), p)).mounted.add(p);
        }
        for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy())
            if (m.getCaptain() != null && m.getCaptain().getAICoreId() != null) onShips.add(m.getCaptain().getAICoreId());
        // Crab Shack's Foul Machinery: every core's points x1.5 while an officer has the skill. 0.5.141: counted in mult();
        // the core's own memory is not written (the value grew x1.5 with every plan on a core Crab Shack never resets,
        // and Crab Shack multiplied a placed core again)
        boolean foul = false;
        for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
            PersonAPI p = m.getCaptain();
            if (p != null && !p.isAICore() && p.getStats() != null && p.getStats().hasSkill("cs_foulMachinery")) foul = true;
        }
        Map<String, Integer> items = new TreeMap<>();
        count(cargo, items);
        count(storage, items);
        for (Map.Entry<String, Integer> e : items.entrySet()) {
            String id = e.getKey();
            if (JAORatings.ruleMatches("core_manual", id)) continue;
            // a core that is one person in the whole game: making it again hands back (and can reset) the one on a ship
            boolean unique = JAORatings.ruleMatches("core_unique", id);
            if (unique && onShips.contains(id)) continue;
            AICoreOfficerPlugin plugin = plugin(id);
            if (plugin == null) continue;
            PersonAPI p = create(plugin, id);
            if (p == null || aboard(p)) continue;
            // a mod's plugin that hands back the same person every time has one core, however many items there are
            if (!unique && e.getValue() > 1 && create(plugin, id) == p) unique = true;
            Core c = bySig.computeIfAbsent(signature(p), k -> new Core(id, coreName(id), p));
            c.free += unique ? 1 : e.getValue();
        }
        cores.addAll(bySig.values());
        foulNow = foul;
    }

    /** 0.5.141: an officer in the fleet has Crab Shack's Foul Machinery (set by read() for each plan). */
    private static boolean foulNow;

    /**
     * Crab Shack's Foul Machinery on a core it has not marked yet: x1.5, as its controller hullmod does once the core is
     * on a ship (cs_controllerMod: not for persons in importantPeople, once per person by the $cs_foulMachinery flag).
     */
    static float foulFactor(boolean foul, boolean marked, boolean important) {
        return foul && !marked && !important ? 1.5f : 1f;
    }

    /** Commodities in this cargo, by id (all of them; read keeps those with an officer plugin, as the game's picker does). */
    private static void count(CargoAPI c, Map<String, Integer> out) {
        if (c == null) return;
        for (CargoStackAPI s : c.getStacksCopy()) {
            if (s == null || !s.isCommodityStack() || s.getCommodityId() == null) continue;
            int n = (int) Math.floor(s.getSize() + 0.001f);
            if (n > 0) out.merge(s.getCommodityId(), n, Integer::sum);
        }
    }

    /** A captain for one core, as the game's picker makes it; null when its mod makes none. */
    private static PersonAPI create(AICoreOfficerPlugin plugin, String id) {
        try {
            PersonAPI p = plugin.createPerson(id, Factions.PLAYER, new Random());
            if (p == null || p.getStats() == null) return null;
            if (p.getAICoreId() == null) p.setAICoreId(id);
            return id.equals(p.getAICoreId()) ? p : null;
        } catch (Throwable t) {
            Global.getLogger(JAOCores.class).warn("Auto Outfitting: the officer for " + id + " couldn't be made; that core is left in cargo", t);
            return null;
        }
    }

    private static boolean aboard(PersonAPI p) {
        if (p.isPlayer() || p == Global.getSector().getPlayerPerson()) return true;
        for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) if (m.getCaptain() == p) return true;
        return false;
    }

    static String coreName(String id) {
        try { return Global.getSettings().getCommoditySpec(id).getName(); } catch (Throwable t) { return id; }
    }

    private int coreOf(PersonAPI p) {
        if (p != null) for (int c = 0; c < cores.size(); c++) for (PersonAPI x : cores.get(c).mounted) if (x == p) return c;
        return -1;
    }

    /** jao_rules core_ships: the ships a core is for. No row: any automated ship. */
    static boolean goesOn(String coreId, FleetMemberAPI m) {
        float r = rule("core_ships", coreId, m);
        return Float.isNaN(r) ? !JAORatings.ruleMatches("core_ships", coreId) : r > 0f;
    }

    /**
     * The value a rule kind gives an id on this ship: the first row for the id (or pattern) with a condition the ship
     * meets. Row value: condition=number, split by ;. NaN: none.
     */
    static float rule(String kind, String id, FleetMemberAPI m) {
        for (String[] r : JAORatings.rulesOf(kind)) {
            if (!JAORatings.glob(r[1], id)) continue;
            for (String part : r[2].split(";")) {
                int eq = part.lastIndexOf('=');
                if (eq <= 0 || !isShip(part.substring(0, eq).trim(), m)) continue;
                try { return Float.parseFloat(part.substring(eq + 1).trim()); } catch (NumberFormatException ignored) { }
            }
        }
        return Float.NaN;
    }

    /** A rule's ship condition: *, a hull size, BAYS, a manufacturer, or a hull id, hullmod or hull tag (patterns allowed). */
    static boolean isShip(String w, FleetMemberAPI m) {
        if ("*".equals(w)) return true;
        com.fs.starfarer.api.combat.ShipHullSpecAPI h = m.getHullSpec();
        if ("BAYS".equals(w)) return m.getNumFlightDecks() > 0;
        if (w.equals(String.valueOf(h.getHullSize())) || w.equals(h.getManufacturer())) return true;
        if (JAORatings.glob(w, h.getHullId()) || JAORatings.glob(w, h.getBaseHullId())) return true;
        for (String mod : m.getVariant().getHullMods()) if (JAORatings.glob(w, mod)) return true;
        for (String tag : h.getTags()) if (JAORatings.glob(w, tag)) return true;
        return false;
    }

    /**
     * What a core's own skills do in battle that the ship's stats don't show (combat listeners), as a multiplier on the
     * build score: jao_rules core_skill, percent by ship.
     */
    static float hidden(PersonAPI p, FleetMemberAPI m) {
        float f = 1f;
        if (p == null || p.getStats() == null) return f;
        for (com.fs.starfarer.api.characters.MutableCharacterStatsAPI.SkillLevelAPI l : p.getStats().getSkillsCopy()) {
            if (l == null || l.getSkill() == null || l.getLevel() <= 0f) continue;
            float r = rule("core_skill", l.getSkill().getId(), m);
            if (!Float.isNaN(r)) f *= 1f + r / 100f;
        }
        return f;
    }

    /** The ship has no automated ship penalty under this captain: its own tag, or a core that lifts it (core_points 0). */
    static boolean free(FleetMemberAPI m, PersonAPI p) {
        if (p != null && p.getAICoreId() != null && rule("core_points", p.getAICoreId(), m) == 0f) return true;
        // 0.5.138: a skill that lifts it (Cerebral Symbiance)
        if (p != null && p.getStats() != null)
            for (String[] r : JAORatings.rulesOf("core_free_skill")) if (p.getStats().hasSkill(r[1])) return true;
        // Nightcross' Project: GHOST sets the tag for its own cores and takes it off with them
        if (!noPenalty(m) || m.getVariant().hasTag("na_fulldive_nopenalty_set")) return false;
        // a tag such a skill put on the ship goes with its captain
        for (String[] r : JAORatings.rulesOf("core_free_skill"))
            if (!r[2].isEmpty() && m.getVariant().hasTag(r[2])) return m.getHullSpec().hasTag(com.fs.starfarer.api.impl.campaign.ids.Tags.TAG_AUTOMATED_NO_PENALTY)
                    || m.getVariant().hasTag(com.fs.starfarer.api.impl.campaign.ids.Tags.TAG_AUTOMATED_NO_PENALTY);
        return true;
    }

    /** The multipliers the cores had when the plan started: some skills write to the captain's memory when they're read. */
    private static float mult(PersonAPI p, FleetMemberAPI m) {
        com.fs.starfarer.api.campaign.rules.MemoryAPI mem = p.getMemoryWithoutUpdate();
        float mult = mem.getFloat(AICoreOfficerPlugin.AUTOMATED_POINTS_MULT);
        String id = p.getAICoreId();
        if (id == null || m.getCaptain() == p) return mult;
        if (foulNow) {
            boolean important = false;
            try { important = Global.getSector().getImportantPeople().containsPerson(p); } catch (Throwable ignored) { }
            mult *= foulFactor(true, mem.getBoolean("$cs_foulMachinery"), important);
        }
        // the multiplier a skill changed for the ship the core is on now
        if (mem.contains("$na_fulldive_origmult")) mult = mem.getFloat("$na_fulldive_origmult");
        if (mem.contains("$sotf_dcontingent_origmult")) mult = mem.getFloat("$sotf_dcontingent_origmult");
        float r = rule("core_points", id, m);
        if (!Float.isNaN(r) && r > 0f) mult = r;
        if (p.getStats().hasSkill("sotf_derelictcontingentp"))
            mult -= 0.2f * Math.min(4, com.fs.starfarer.api.impl.campaign.DModManager.getNumDMods(m.getVariant()));
        return mult;
    }

    /** Automated ship points of a ship under this captain, the game's count (getAutomatedPoints). */
    static int points(FleetMemberAPI m, PersonAPI p) {
        if (free(m, p)) return 0;
        float mult = 1f, value = 0f, dp = m.getDeploymentPointsCost();
        if (p != null && p.getMemoryWithoutUpdate() != null) {
            value = p.getMemoryWithoutUpdate().getFloat(AICoreOfficerPlugin.AUTOMATED_POINTS_VALUE);
            mult = mult(p, m);
            if (p.getAICoreId() != null && m.getCaptain() != p) mult = scaled(p.getAICoreId(), mult, m, dp);
        }
        return points(dp, mult, value);
    }

    static int points(float dp, float mult, float value) {
        return Math.round(value + Math.round(dp * (mult == 0f ? 1f : mult)));
    }

    /**
     * Ship Mastery System's pseudocores (commodity tag sms_scale_auto_pts): the mod sets the multiplier again at every
     * fleet sync, so the points follow the hull's own deployment points, and the Amorphous one's falls with mastery
     * points spent on the hull (PseudocorePlugin.Handler, 2.1.1).
     */
    private static float scaled(String id, float mult, FleetMemberAPI m, float dp) {
        try {
            if (!Global.getSettings().getCommoditySpec(id).hasTag("sms_scale_auto_pts") || dp <= 0f) return mult;
            AICoreOfficerPlugin pl = plugin(id);
            Object base = pl == null ? null : JAORefl.call(pl, "getAIPointsMult");
            float b = base instanceof Float ? (Float) base : mult;
            if ("sms_amorphous_pseudocore".equals(id)) b = Math.max(1f, b - 0.01f * (int) (mastery(m) / 25f));
            return b * m.getUnmodifiedDeploymentPointsCost() / dp;
        } catch (Throwable t) {
            return mult;
        }
    }

    private static java.lang.invoke.MethodHandle masteryPoints;
    private static boolean masteryTried;

    private static float mastery(FleetMemberAPI m) {
        try {
            if (!masteryTried) {
                masteryTried = true;
                Class<?> c = Class.forName("shipmastery.ShipMastery", true, Global.getSettings().getScriptClassLoader());
                masteryPoints = java.lang.invoke.MethodHandles.publicLookup().findStatic(c, "getPlayerMasteryPoints",
                        java.lang.invoke.MethodType.methodType(float.class, com.fs.starfarer.api.combat.ShipHullSpecAPI.class));
            }
            return masteryPoints == null ? 0f : (float) masteryPoints.invoke(m.getHullSpec());
        } catch (Throwable t) {
            return 0f;
        }
    }

    /** The skill's readiness bonus in percent at this many points (getThresholdBasedRoundedBonus). Pure. */
    static int bonus(float points, float limit, float max) {
        if (!(limit > 0f)) return points > 0f ? 0 : Math.round(max);
        float b = max * limit / Math.max(points, limit);
        if (b > 0f && b < 1f) b = 1f;
        if (max > 1f && b < max) b = Math.min(b, max - 1f);
        return Math.round(b);
    }

    /** What starting at this readiness is worth: the model's value, less LOW_CR per point under the ship's degrade line. Pure. */
    static float readiness(JAOModel.Ship s, float cr) {
        float f = JAOModel.crStart(s, JAOModel.clamp(cr, 0f, 1f));
        if (cr < s.degradeAt) f *= Math.max(NO_CR, 1f - LOW_CR * (s.degradeAt - cr));
        return cr <= 0f ? f * NO_CR : f;
    }

    /** Max CR without the automated ship penalty and what the skill gives back of it. Pure. */
    static float baseCr(JAOModel.Ship s) {
        return Float.isNaN(s.autoCr) ? s.rawCr : s.rawCr - s.autoCr + Automated.MAX_CR_PENALTY;
    }

    /** Scores ships and cores for about budgetMs; true when placement is done. */
    boolean step(long budgetMs) {
        if (done) return true;
        long t0 = System.nanoTime(), end = t0 + budgetMs * 1_000_000L;
        if (startNanos == 0L) startNanos = t0;
        int nc = cores.size() + 1, cells = cells();
        while (next < cells && System.nanoTime() < end) {
            // the ships that take a core in every column, then the others once under the captain they have
            int s = next < movable * nc ? next / nc : movable + next - movable * nc, c = next < movable * nc ? next % nc : 0;
            next++;
            FleetMemberAPI m = ships.get(s);
            if (civilian.get(s)) continue;
            PersonAPI p = s >= movable ? captainNow(m) : c == 0 ? null : c == now[s] ? m.getCaptain() : cores.get(c - 1).sample;
            if (s < movable && c > 0 && !goesOn(cores.get(c - 1).id, m)) continue;
            try {
                // some mods' skills write the points multiplier to the captain while its ship is read
                com.fs.starfarer.api.campaign.rules.MemoryAPI mem = p == null ? null : p.getMemoryWithoutUpdate();
                boolean has = mem != null && mem.contains(AICoreOfficerPlugin.AUTOMATED_POINTS_MULT);
                float mult = has ? mem.getFloat(AICoreOfficerPlugin.AUTOMATED_POINTS_MULT) : 0f;
                try {
                    cell[s][c] = fleet.scoreWithCore(m, p);
                } finally {
                    if (has) mem.set(AICoreOfficerPlugin.AUTOMATED_POINTS_MULT, mult);
                }
            } catch (Throwable t) {
                if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
                Global.getLogger(JAOCores.class).warn("Auto Outfitting: core placement couldn't score " + m.getShipName(), t);
            }
        }
        if (next < cells) return false;
        if (solver == null) {
            JAOPlanTimes.recordCells(cells, (System.nanoTime() - startNanos) / 1e9f);
            solver = solver();
        }
        while (!solver.step()) if (System.nanoTime() >= end) return false;
        finish(solver.best);
        return true;
    }

    private int cells() { return movable * (cores.size() + 1) + ships.size() - movable; }

    String progress() {
        int cells = cells();
        return "Placing AI cores (" + Math.min(next + 1, cells) + " of " + cells + ")";
    }

    private static PersonAPI captainNow(FleetMemberAPI m) {
        PersonAPI c = m.getCaptain();
        return c == null || c.isDefault() ? null : c;
    }

    /** The tables for the search: worth by ship, core (0: none) and readiness bonus, and points. */
    private Solver solver() {
        int n = movable, nc = cores.size() + 1, nb = Math.round(maxBonus) + 1;
        float[][][] v = new float[n][nc][nb];
        int[][] pts = new int[n][nc];
        boolean[][] may = new boolean[n][nc];
        // a hull with nothing on it yet has no score to raise: it takes what each core is worth on the other ships
        float[] mean = new float[nc];
        for (int c = 1; c < nc; c++) {
            float sum = 0f;
            int k = 0;
            for (int s = 0; s < n; s++) if (valid(cell[s][0]) && valid(cell[s][c])) { sum += share(s, c); k++; }
            mean[c] = k > 0 ? sum / k : 1f + 0.06f * Math.max(0, cores.get(c - 1).sample.getStats().getLevel());
        }
        for (int s = 0; s < n; s++) {
            FleetMemberAPI m = ships.get(s);
            float dp = JAOOfficers.dp(m);
            for (int c = 0; c < nc; c++) {
                may[s][c] = c == 0 || c == now[s] || goesOn(cores.get(c - 1).id, m);
                if (!may[s][c]) continue;
                pts[s][c] = points(m, c == 0 ? null : c == now[s] ? m.getCaptain() : cores.get(c - 1).sample);
                if (civilian.get(s)) {
                    // a civilian ship's core stays unless a warship or the points can use it
                    if (c > 0 && c == now[s]) Arrays.fill(v[s][c], 0.002f * dp);
                    continue;
                }
                JAOFleetPlan.CoreScore x = cell[s][c], none = cell[s][0];
                boolean known = valid(none) && valid(x);
                PersonAPI p = c == 0 ? null : c == now[s] ? m.getCaptain() : cores.get(c - 1).sample;
                // a core's skills only add; a lower score comes from how its personality flies the model's ship
                float share = c == 0 ? 1f : Math.max(1f + 0.005f * cores.get(c - 1).sample.getStats().getLevel(), known ? share(s, c) : mean[c]) * hidden(p, m);
                boolean free = free(m, p);
                for (int b = 0; b < nb; b++) v[s][c][b] = dp * share * factor(known ? x : none, free, b);
            }
            if (civilian.get(s)) continue;
            for (int c = 1; c < nc; c++) {
                if (!may[s][c]) continue;
                for (int b = 0; b < nb; b++) {
                    if (c == now[s]) v[s][c][b] += STAY * Math.max(0f, v[s][c][b] - v[s][0][b]);
                    else v[s][c][b] -= MIN_GAIN * dp;
                }
            }
        }
        float[] other = new float[nb];
        int otherPts = 0;
        for (int s = n; s < ships.size(); s++) {
            otherPts += points(ships.get(s), captainNow(ships.get(s)));
            if (civilian.get(s) || !valid(cell[s][0])) continue;
            for (int b = 0; b < nb; b++) other[b] += JAOOfficers.dp(ships.get(s)) * factor(cell[s][0], free(ships.get(s), captainNow(ships.get(s))), b);
        }
        int mine = otherPts;
        for (int s = 0; s < n; s++) mine += pts[s][now[s]];
        // points the game counts that this doesn't (a mod's own rule) stay in the total
        int[] avail = new int[nc];
        avail[0] = n;
        for (int c = 1; c < nc; c++) avail[c] = cores.get(c - 1).count();
        Solver x = new Solver(v, pts, may, other, otherPts + pointsNow - mine, avail, now, limit, skill ? maxBonus : 0f);
        if (pointsNow != mine) Global.getLogger(JAOCores.class).info("Auto Outfitting: automated ship points: the game counts " + pointsNow + ", the plan " + mine + "; the difference is kept");
        return x;
    }

    private static boolean valid(JAOFleetPlan.CoreScore x) {
        return x != null && x.score > 0f && !Float.isNaN(x.score) && !Float.isInfinite(x.score);
    }

    /** The ship's score under core c over its score with none, both without what their readiness does. */
    private float share(int s, int c) {
        JAOFleetPlan.CoreScore x = cell[s][c], none = cell[s][0];
        return (x.score / crPart(x)) / (none.score / crPart(none));
    }

    private static float crPart(JAOFleetPlan.CoreScore x) {
        return x.ship == null ? 1f : Math.max(0.01f, JAOModel.crStart(x.ship, x.ship.maxCr));
    }

    /** A ship's readiness factor with the skill's bonus at b percent; a free ship has no penalty and takes no bonus. */
    private static float factor(JAOFleetPlan.CoreScore x, boolean free, int b) {
        if (x == null || x.ship == null) return 1f;
        return readiness(x.ship, baseCr(x.ship) - (free ? 0f : Automated.MAX_CR_PENALTY - b / 100f));
    }

    /**
     * Which core goes on which ship for the most fleet worth: the sum over the ships of v[ship][core][bonus], where bonus
     * comes from everyone's points. Starts from what is there, from nothing, and from the best cores per point at several
     * readiness targets; each start is then improved by single changes, swaps and pairs of changes until none gains. No
     * game calls.
     */
    static final class Solver {
        final float[][][] v;
        final int[][] pts;
        final boolean[][] may;
        final float[] other;
        final int otherPts, n, nc;
        final int[] avail, now;
        final float limit, max;
        private final List<int[]> starts = new ArrayList<>();
        private int at;
        int[] best;
        float bestWorth = Float.NEGATIVE_INFINITY;

        Solver(float[][][] v, int[][] pts, boolean[][] may, float[] other, int otherPts, int[] avail, int[] now, float limit, float max) {
            this.v = v; this.pts = pts; this.may = may; this.other = other; this.otherPts = otherPts; this.avail = avail; this.now = now; this.limit = limit; this.max = max;
            n = v.length;
            nc = avail.length;
            best = now.clone();
            Set<String> seen = new HashSet<>();
            add(now.clone(), seen);
            add(new int[n], seen);
            int top = Math.round(max);
            for (int b = top; b >= Math.min(top, 30); b -= 5) {
                float dense = 0f;
                for (int s = 0; s < n; s++) for (int c = 1; c < nc; c++) if (may[s][c] && pts[s][c] > pts[s][0]) dense = Math.max(dense, (v[s][c][b] - v[s][0][b]) / (pts[s][c] - pts[s][0]));
                for (int k = 0; k <= 12; k++) {
                    add(greedy(b, k == 12 ? 0f : dense * (float) Math.pow(0.7, k)), seen);
                    if (dense <= 0f) break;
                }
                if (top == 0) break;
            }
        }

        private void add(int[] a, Set<String> seen) { if (seen.add(Arrays.toString(a))) starts.add(a); }

        private int[] greedy(int b, float perPoint) {
            int[] a = new int[n], left = avail.clone();
            boolean[] set = new boolean[n];
            for (int round = 0; round < n; round++) {
                int bs = -1, bc = 0;
                float most = 0f;
                for (int s = 0; s < n; s++) {
                    if (set[s]) continue;
                    for (int c = 1; c < nc; c++) {
                        if (!may[s][c] || left[c] <= 0) continue;
                        float g = v[s][c][b] - v[s][0][b] - perPoint * (pts[s][c] - pts[s][0]);
                        if (g > most) { most = g; bs = s; bc = c; }
                    }
                }
                if (bs < 0) break;
                a[bs] = bc;
                left[bc]--;
                set[bs] = true;
            }
            return a;
        }

        int points(int[] a) {
            int p = otherPts;
            for (int s = 0; s < n; s++) p += pts[s][a[s]];
            return p;
        }

        /** The fleet's worth; fewer points win a tie. */
        float worth(int[] a) {
            int p = points(a), b = bonus(p, limit, max);
            float sum = other[b];
            for (int s = 0; s < n; s++) sum += v[s][a[s]][b];
            return sum - 1e-6f * p;
        }

        /** One start improved to its best; true when every start is done. */
        boolean step() {
            if (at >= starts.size()) return true;
            int[] a = starts.get(at++), left = avail.clone();
            for (int s = 0; s < n; s++) left[a[s]]--;
            float w = worth(a);
            // pairs of changes cost (ships x cores)^2: on small fleets only
            boolean pairs = n * nc <= 160;
            for (int iter = 0; iter < 100; iter++) {
                int[] found = null;
                float most = w + Math.max(1e-5f, Math.abs(w) * 1e-6f);
                for (int s = 0; s < n; s++) {
                    int was = a[s];
                    for (int c = 0; c < nc; c++) {
                        if (c == was || !may[s][c] || (c > 0 && left[c] <= 0)) continue;
                        a[s] = c;
                        float x = worth(a);
                        if (x > most) { most = x; found = new int[]{s, c}; }
                    }
                    a[s] = was;
                    for (int t = s + 1; t < n; t++) {
                        int other = a[t];
                        if (other == was || !may[s][other] || !may[t][was]) continue;
                        a[s] = other; a[t] = was;
                        float x = worth(a);
                        if (x > most) { most = x; found = new int[]{s, other, t, was}; }
                        a[s] = was; a[t] = other;
                    }
                }
                if (found == null && pairs) found = pair(a, left, most);
                if (found == null) break;
                for (int i = 0; i < found.length; i += 2) { left[a[found[i]]]++; a[found[i]] = found[i + 1]; left[found[i + 1]]--; }
                w = worth(a);
            }
            if (w > bestWorth) { bestWorth = w; best = a; }
            return at >= starts.size();
        }

        /** Two ships changed at once: one gives up points or a core the other uses. */
        private int[] pair(int[] a, int[] left, float most) {
            int[] found = null;
            for (int s = 0; s < n; s++) for (int t = 0; t < n; t++) {
                if (s == t) continue;
                int ws = a[s], wt = a[t];
                for (int c = 0; c < nc; c++) {
                    if (c == ws || !may[s][c]) continue;
                    for (int d = 0; d < nc; d++) {
                        if (d == wt || !may[t][d] || (c == d && t < s)) continue;
                        int needC = 1 - (ws == c ? 1 : 0) - (wt == c ? 1 : 0) + (c == d ? 1 : 0), needD = 1 - (ws == d ? 1 : 0) - (wt == d ? 1 : 0) + (c == d ? 1 : 0);
                        if ((c > 0 && left[c] < needC) || (d > 0 && left[d] < needD)) continue;
                        a[s] = c; a[t] = d;
                        float x = worth(a);
                        if (x > most) { most = x; found = new int[]{s, c, t, d}; }
                        a[s] = ws; a[t] = wt;
                    }
                }
            }
            return found;
        }
    }

    private void finish(int[] a) {
        done = true;
        pointsAfter = solver.points(a);
        bonusAfter = skill ? bonus(pointsAfter, limit, maxBonus) : 0;
        // the person for each ship: the one it has, then the kind's others that are on a ship now, then new ones
        PersonAPI[] who = new PersonAPI[movable];
        Map<PersonAPI, Boolean> taken = new IdentityHashMap<>();
        for (int s = 0; s < movable; s++) if (a[s] > 0 && a[s] == now[s]) { who[s] = ships.get(s).getCaptain(); taken.put(who[s], true); }
        Map<PersonAPI, FleetMemberAPI> from = new IdentityHashMap<>();
        for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) if (m.getCaptain() != null) from.put(m.getCaptain(), m);
        for (int s = 0; s < movable; s++) {
            if (a[s] == 0 || who[s] != null) continue;
            Core c = cores.get(a[s] - 1);
            for (PersonAPI p : c.mounted) if (who[s] == null && !taken.containsKey(p)) who[s] = p;
            if (who[s] == null) {
                who[s] = !c.sampleUsed && c.mounted.isEmpty() ? c.sample : create(plugin(c.id), c.id);
                c.sampleUsed = true;
                if (who[s] != null && taken.containsKey(who[s])) who[s] = null;
            }
            if (who[s] != null) taken.put(who[s], true);
        }
        for (int s = 0; s < movable; s++) {
            FleetMemberAPI m = ships.get(s);
            PersonAPI was = captainNow(m);
            if (was == who[s]) continue;
            captains.put(m.getId(), who[s]);
            moves.add(JAOOfficers.shipName(m) + ": " + (was == null ? "no core" : coreName(was.getAICoreId())) + " -> " + (who[s] == null ? "no core" : coreName(who[s].getAICoreId())));
        }
        // a core taken from a ship that isn't in the placement (mothballed)
        for (int s = 0; s < movable; s++) {
            FleetMemberAPI m = who[s] == null ? null : from.get(who[s]);
            if (m == null || m == ships.get(s) || ships.indexOf(m) >= 0 && ships.indexOf(m) < movable) continue;
            captains.put(m.getId(), null);
            moves.add(JAOOfficers.shipName(m) + ": " + coreName(who[s].getAICoreId()) + " -> no core");
        }
        fleet.captains.putAll(captains);
        for (int c = 0; c < cores.size(); c++) {
            int left = cores.get(c).count();
            for (int s = 0; s < movable; s++) if (a[s] == c + 1) left--;
            if (left > 0) unused.add((left > 1 ? left + " " : "") + cores.get(c).name);
        }
        log(a);
    }

    private void log(int[] a) {
        StringBuilder why = new StringBuilder();
        int nb = Math.round(maxBonus), b = bonusAfter;
        for (int s = 0; s < movable; s++) {
            why.append(s == 0 ? "" : "; ").append(JAOOfficers.shipName(ships.get(s))).append(" (").append(ships.get(s).getHullSpec().getHullId()).append(") ")
                    .append(a[s] == 0 ? "none" : cores.get(a[s] - 1).id).append(", ").append(solver.pts[s][a[s]]).append(" points");
            if (a[s] > 0 && !civilian.get(s)) {
                float none = solver.v[s][0][Math.min(b, nb)];
                why.append(", +").append(none > 0f ? Math.round((solver.v[s][a[s]][Math.min(b, nb)] / none - 1f) * 100f) : 0).append("%");
            }
        }
        Global.getLogger(JAOCores.class).info("Auto Outfitting: AI core placement: points " + pointsNow + " -> " + pointsAfter + " of " + Math.round(limit)
                + ", readiness bonus " + bonusNow + "% -> " + bonusAfter + "%" + (skill ? "" : " (no Automated Ships skill)") + ", " + solver.starts.size() + " starts: " + why
                + (unused.isEmpty() ? "" : "; not placed: " + String.join(", ", unused)));
    }

    /** Nothing moves (the placement failed). */
    void drop() {
        done = true;
        for (String id : captains.keySet()) fleet.captains.remove(id);
        captains.clear();
        moves.clear();
        pointsAfter = pointsNow;
        bonusAfter = bonusNow;
    }

    /**
     * Moves the cores (before the refit): off the ships that give one up, then onto their new ships; new ones leave cargo,
     * then storage, and the ones no ship keeps go into cargo, as the game's picker does. Returns ships changed.
     */
    int apply() {
        if (captains.isEmpty()) return 0;
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        Map<String, FleetMemberAPI> byId = new LinkedHashMap<>();
        for (FleetMemberAPI m : pf.getFleetData().getMembersListCopy()) byId.put(m.getId(), m);
        Map<PersonAPI, Boolean> off = new IdentityHashMap<>();
        Set<String> skip = new HashSet<>();
        int changed = 0;
        // 0.5.141: a core in hand (off a ship or out of cargo, not on its new ship yet) goes to cargo when a ship's stats
        // update throws part way; the cores taken off were lost then
        PersonAPI inHand = null;
        FleetMemberAPI inHandFor = null;
        try {
            for (String id : captains.keySet()) {
                FleetMemberAPI m = byId.get(id);
                PersonAPI was = m == null ? null : captainNow(m);
                if (m == null || (was != null && !movable(was))) { skip.add(id); continue; }
                if (was != null) off.put(was, true);
                m.setCaptain(null);
            }
            for (Map.Entry<String, PersonAPI> e : captains.entrySet()) {
                FleetMemberAPI m = byId.get(e.getKey());
                PersonAPI p = e.getValue();
                if (skip.contains(e.getKey())) continue;
                if (p != null) {
                    if (off.remove(p) == null && !take(p.getAICoreId())) {
                        Global.getLogger(JAOCores.class).warn("Auto Outfitting: the " + p.getAICoreId() + " for " + m.getShipName() + " wasn't in cargo or storage any more");
                        continue;
                    }
                    inHand = p;
                    inHandFor = m;
                    m.setCaptain(p);
                    inHand = null;
                }
                changed++;
            }
        } finally {
            try {
                if (inHand != null && (inHandFor == null || inHandFor.getCaptain() != inHand)) cargo.addCommodity(inHand.getAICoreId(), 1f);
                for (PersonAPI p : off.keySet()) cargo.addCommodity(p.getAICoreId(), 1f);
            } catch (Throwable t) {
                Global.getLogger(JAOCores.class).error("Auto Outfitting: couldn't put the AI cores taken off ships back into cargo", t);
            }
        }
        try { pf.getFleetData().setSyncNeeded(); pf.getFleetData().syncIfNeeded(); } catch (Throwable ignored) { }
        int points = 0;
        try { points = Math.round(BaseSkillEffectDescription.getAutomatedPoints(pf.getFleetData(), Global.getSector().getPlayerStats())); } catch (Throwable ignored) { }
        Global.getLogger(JAOCores.class).info("Auto Outfitting: AI cores placed: " + String.join("; ", moves) + "; automated ship points " + points + " of " + Math.round(limit) + " (planned " + pointsAfter + ")");
        return changed;
    }

    private boolean take(String id) {
        for (CargoAPI c : new CargoAPI[]{cargo, storage}) {
            if (c == null || c.getCommodityQuantity(id) < 0.999f) continue;
            c.removeCommodity(id, 1f);
            return true;
        }
        return false;
    }
}
