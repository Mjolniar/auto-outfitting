package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoStackAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.characters.SkillSpecAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Specialists from Jaydee Proficiencies (0.5.138, user 12/16: "ADD SPECIALIST SUPPORT"). Optional: without the mod
 * nothing here does anything. The mod's data is read through its public methods; its classes are never named in the jar.
 *  - Who: every hired specialist and apprentice (the player too) who commands a ship in the plan. Types and skill trees
 *    come from the mod's registry, so types other mods add count as well.
 *  - Fits see the skills through the captain's stats (JAOShip.applyCaptain); what runs in combat listeners comes from
 *    jao_rules skill_combat.
 *  - Skill picks: a specialist with an open skill point gets the skill that does most for the build score of their ship's
 *    planned fit. The tiers, exclusive groups and item costs are the mod's. A skill that takes an item, or one the score
 *    can't read, is only named. Apply uses the mod's own addSkill, which its skill screen can undo.
 */
final class JAOSpecialists {
    /** Sector persistent data key of the panel box (per save; on until the player turns it off). */
    static final String PICK = "jao_specialistSkills";
    private static final String DATA = "$jdp_specialist_data", NOBODY = "jdp_default_specialist", DUMMY = "jdp_dummy";
    /** A skill must add this share of the score to be picked. */
    static final float MIN_GAIN = 0.001f;

    static boolean pick() {
        try {
            Object o = Global.getSector().getPersistentData().get(PICK);
            return !(o instanceof Boolean) || (Boolean) o;
        } catch (Throwable t) { return true; }
    }

    // ---- the mod's data ----

    private static final Map<String, MethodHandle> HANDLES = new HashMap<>();

    /** target.name(args), by the argument types given; null when it fails. */
    private static Object call(Object target, String name, Class<?> result, Class<?>[] types, Object... args) {
        if (target == null) return null;
        try {
            String key = target.getClass().getName() + "." + name + types.length;
            MethodHandle h = HANDLES.get(key);
            if (h == null) {
                h = MethodHandles.publicLookup().findVirtual(target.getClass(), name, MethodType.methodType(result, types));
                HANDLES.put(key, h);
            }
            Object[] all = new Object[args.length + 1];
            all[0] = target;
            System.arraycopy(args, 0, all, 1, args.length);
            return h.invokeWithArguments(all);
        } catch (Throwable t) {
            Global.getLogger(JAOSpecialists.class).warn("Auto Outfitting: specialist data: " + name + " couldn't be read", t);
            return null;
        }
    }

    private static Object data() {
        try { return Global.getSector().getMemoryWithoutUpdate().get(DATA); } catch (Throwable t) { return null; }
    }

    /** The hired specialists and the apprentices, as the mod's own objects. */
    private static List<?> hired() {
        Object o = JAORefl.call(data(), "getAllHired");
        return o instanceof List ? (List<?>) o : new ArrayList<>();
    }

    static PersonAPI person(Object specialist) {
        Object p = JAORefl.call(specialist, "getPerson");
        return p instanceof PersonAPI ? (PersonAPI) p : null;
    }

    private static Map<?, ?> active(Object specialist) {
        Object o = JAORefl.call(specialist, "getActiveSkills");
        return o instanceof Map ? (Map<?, ?>) o : new HashMap<>();
    }

    /** Skill points the specialist has left. */
    private static int open(Object specialist) {
        Object l = JAORefl.call(specialist, "getLevel");
        return l instanceof Integer ? (Integer) l - active(specialist).size() : 0;
    }

    /** One group of the mod's skill tree: skills (item each one takes, null for none), the earlier picks it needs. */
    static final class Section {
        final Map<String, String> skills = new TreeMap<>();
        int needs;
        boolean exclusive;
    }

    private static List<Section> sections(Object specialist) {
        List<Section> out = new ArrayList<>();
        boolean dummy = DUMMY.equals(JAORefl.call(specialist, "getProficiencySpecId"));
        // someone whose mentor is gone has no tree of their own
        if (dummy && NOBODY.equals(JAORefl.call(specialist, "getMentor"))) return out;
        Object plugin = JAORefl.call(specialist, "getProficiencyPlugin");
        Object list = call(plugin, "getSections", List.class, new Class<?>[]{Boolean.class}, !dummy);
        if (!(list instanceof List)) return out;
        for (Object o : (List<?>) list) {
            Section s = new Section();
            Object skills = JAORefl.call(o, "getSkills"), items = JAORefl.call(o, "getSkillItemMap");
            Object needs = JAORefl.call(o, "getPreviousSkillsRequirement"), excl = JAORefl.call(o, "isMutuallyExclusive");
            if (!(skills instanceof Map)) continue;
            s.needs = needs instanceof Integer ? (Integer) needs : 0;
            s.exclusive = Boolean.TRUE.equals(excl);
            for (Object id : ((Map<?, ?>) skills).keySet()) {
                Object item = items instanceof Map ? ((Map<?, ?>) items).get(id) : null;
                s.skills.put(String.valueOf(id), item == null ? null : itemName(item));
            }
            out.add(s);
        }
        return out;
    }

    private static String itemName(Object item) {
        try { return ((CargoStackAPI) item).getDisplayName(); } catch (Throwable t) { return "an item"; }
    }

    /** The skills that can be taken next: {id, item or null}. had: the skills taken. The same rules as the mod's screen. */
    static List<String[]> next(List<Section> tree, java.util.Collection<String> had) {
        List<String[]> out = new ArrayList<>();
        int before = 0;
        for (Section s : tree) {
            int here = 0;
            for (String id : s.skills.keySet()) if (had.contains(id)) here++;
            if (before >= s.needs && !(s.exclusive && here > 0))
                for (Map.Entry<String, String> e : s.skills.entrySet()) if (!had.contains(e.getKey())) out.add(new String[]{e.getKey(), e.getValue()});
            before += here;
        }
        return out;
    }

    // ---- what the fits count ----

    /**
     * The specialist skills that count in a fit under this captain: the ones with a jao_rules row (skill_combat,
     * core_free_skill) and a specialist's own skills that change ship stats. Names, sorted.
     */
    static List<String> counted(PersonAPI p) {
        java.util.TreeSet<String> out = new java.util.TreeSet<>();
        if (p == null || p.isDefault() || p.getStats() == null) return new ArrayList<>();
        try {
            for (String kind : new String[]{"skill_combat", "core_free_skill"})
                for (String[] r : JAORatings.rulesOf(kind)) if (p.getStats().hasSkill(r[1])) out.add(skillName(r[1]));
            Object d = data();
            if (d != null) for (Object s : hired()) {
                PersonAPI who = person(s);
                if (who == null || !who.getId().equals(p.getId())) continue;
                for (Object id : active(s).keySet()) {
                    SkillSpecAPI spec = Global.getSettings().getSkillSpec(String.valueOf(id));
                    if (spec != null && p.getStats().hasSkill(spec.getId()) && shipSkill(spec)) out.add(spec.getName());
                }
            }
        } catch (Throwable t) {
            Global.getLogger(JAOSpecialists.class).warn("Auto Outfitting: specialist skills couldn't be read", t);
        }
        return new ArrayList<>(out);
    }

    /** "Specialist skills counted: Dancing, Deep Eutectic Grid", or null. */
    static String line(PersonAPI p) {
        List<String> l = counted(p);
        return l.isEmpty() ? null : "Specialist skills counted: " + String.join(", ", l);
    }

    private static boolean shipSkill(SkillSpecAPI spec) {
        if (spec.getEffectsAPI() == null) return false;
        for (SkillSpecAPI.SkillEffectSpecAPI e : spec.getEffectsAPI())
            if (e != null && e.getType() == com.fs.starfarer.api.characters.SkillEffectType.SHIP) return true;
        return false;
    }

    static String skillName(String id) {
        try { return Global.getSettings().getSkillSpec(id).getName(); } catch (Throwable t) { return id; }
    }

    // ---- skill picks ----

    /** One specialist with a skill point left, and the ship the plan gives them. */
    static final class Pick {
        final Object specialist;
        final PersonAPI person;
        final JAOFleetPlan.ShipPlan ship;
        final List<Section> tree;
        final List<String> had = new ArrayList<>(), take = new ArrayList<>();
        int points;
        float base = Float.NaN;
        List<String[]> options;
        float[] scores;
        int at;
        boolean done;

        Pick(Object specialist, PersonAPI person, JAOFleetPlan.ShipPlan ship, List<Section> tree) { this.specialist = specialist; this.person = person; this.ship = ship; this.tree = tree; }
    }

    final JAOFleetPlan fleet;
    final List<Pick> picks = new ArrayList<>();
    final List<String> lines = new ArrayList<>();
    boolean done;

    JAOSpecialists(JAOFleetPlan fleet) {
        this.fleet = fleet;
        for (Object s : hired()) {
            PersonAPI p = person(s);
            int open = p == null ? 0 : open(s);
            if (open <= 0) continue;
            JAOFleetPlan.ShipPlan on = null;
            for (JAOFleetPlan.ShipPlan x : fleet.ships) if (x.member != null && fleet.captainOf(x.member) == p) on = x;
            if (on == null || on.civilian) continue;
            List<Section> tree = sections(s);
            if (tree.isEmpty()) continue;
            Pick k = new Pick(s, p, on, tree);
            k.points = open;
            for (Object id : active(s).keySet()) k.had.add(String.valueOf(id));
            picks.add(k);
        }
        done = picks.isEmpty();
    }

    /** A specialist on a ship has a skill point left (the box is shown). */
    static boolean present() {
        try {
            if (data() == null) return false;
            List<PersonAPI> on = new ArrayList<>();
            for (com.fs.starfarer.api.fleet.FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) on.add(m.getCaptain());
            for (Object s : hired()) if (on.contains(person(s)) && open(s) > 0) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    String progress() { return "Weighing specialist skills..."; }

    /** At most one build score a call; true when every open point has its answer. */
    boolean step() {
        if (done) return true;
        for (Pick p : picks) {
            if (p.done) continue;
            if (p.options == null) {
                p.options = next(p.tree, p.had);
                p.scores = new float[p.options.size()];
                p.at = 0;
                if (p.options.isEmpty()) { p.done = true; continue; }
            }
            ShipVariantAPI v = p.ship.plan != null ? p.ship.plan : fleet.variantOf.apply(p.ship.member);
            if (Float.isNaN(p.base)) {
                p.base = score(p, v, null);
                // 0.5.141: no base score, no pick (a base that stayed NaN was asked for again on every call)
                if (Float.isNaN(p.base) || Float.isInfinite(p.base)) p.done = true;
                return false;
            }
            if (p.at < p.options.size()) { p.scores[p.at] = score(p, v, p.options.get(p.at)[0]); p.at++; return false; }
            decide(p);
            // 0.5.141: a pick with points left is weighed again (the plan ended here with them unspent)
            if (!p.done) return false;
        }
        done = true;
        return true;
    }

    private float score(Pick p, ShipVariantAPI v, String skill) {
        List<SkillSpecAPI> extra = new ArrayList<>();
        float more = 1f;
        List<String> ids = new ArrayList<>(p.take);
        if (skill != null) ids.add(skill);
        for (String id : ids) {
            SkillSpecAPI spec = Global.getSettings().getSkillSpec(id);
            if (spec != null) extra.add(spec);
            float r = JAOCores.rule("core_skill", id, p.ship.member);
            if (!Float.isNaN(r)) more *= 1f + r / 100f;
        }
        return more * fleet.scoreWithSkills(p.ship.member, v, p.person, extra);
    }

    private void decide(Pick p) {
        int b = best(p.base, p.scores);
        String who = JAOOfficers.name(p.person) + " (" + p.ship.name + ")";
        StringBuilder log = new StringBuilder();
        for (int i = 0; i < p.scores.length; i++) log.append(' ').append(p.options.get(i)[0]).append(' ').append(p.scores[i]);
        Global.getLogger(JAOSpecialists.class).info("Auto Outfitting: specialist skill for " + who + ": base " + p.base + "," + log);
        if (b < 0) {
            List<String> names = new ArrayList<>();
            for (String[] o : p.options) names.add(skillName(o[0]) + (o[1] == null ? "" : " (takes " + o[1] + ")"));
            lines.add(who + ": a skill point is open for " + String.join(" or ", names));
            p.done = true;
            return;
        }
        String[] o = p.options.get(b);
        int percent = Math.round(100f * (p.scores[b] / p.base - 1f));
        String gain = percent >= 1 ? " +" + percent + "% build score" : " under 1% build score";
        if (o[1] != null) {
            lines.add(who + ": " + skillName(o[0]) + " would do the most," + gain + ", and it takes " + o[1]);
            p.done = true;
            return;
        }
        lines.add(who + ": " + skillName(o[0]) + "," + gain);
        p.take.add(o[0]);
        p.had.add(o[0]);
        p.base = p.scores[b];
        p.options = null;
        if (--p.points <= 0) p.done = true;
    }

    /** The option with the best score over base by MIN_GAIN; -1: none. */
    static int best(float base, float[] scores) {
        int b = -1;
        for (int i = 0; i < scores.length; i++)
            if (base > 0f && scores[i] > base * (1f + MIN_GAIN) && (b < 0 || scores[i] > scores[b])) b = i;
        return b;
    }

    int count() {
        int n = 0;
        for (Pick p : picks) n += p.take.size();
        return n;
    }

    /** Takes the skills with the mod's own method; each one is checked again first. Returns how many were taken. */
    int apply() {
        int n = 0;
        for (Pick p : picks) {
            for (String id : p.take) {
                boolean ok = false;
                if (open(p.specialist) > 0) for (String[] o : next(p.tree, ids(active(p.specialist)))) if (o[0].equals(id) && o[1] == null) ok = true;
                if (!ok) break;
                call(p.specialist, "addSkill", void.class, new Class<?>[]{String.class, float.class}, id, 1f);
                if (!active(p.specialist).containsKey(id)) break;
                n++;
                Global.getLogger(JAOSpecialists.class).info("Auto Outfitting: Optimize fleet: " + JAOOfficers.name(p.person) + " took the specialist skill " + id);
            }
            if (!p.take.isEmpty()) try { p.ship.member.updateStats(); } catch (Throwable ignored) { }
        }
        return n;
    }

    private static List<String> ids(Map<?, ?> m) {
        List<String> l = new ArrayList<>();
        for (Object o : m.keySet()) l.add(String.valueOf(o));
        return l;
    }

    /** Nothing is picked (the weighing failed). */
    void drop() {
        done = true;
        picks.clear();
        lines.clear();
    }
}
