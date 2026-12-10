package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipVariantAPI;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Answers Starship Legends' trait suggestions in Optimize fleet (0.5.122, user 12/09: "if one is being offered for a
 * ship at the time, select the one that is better for the ship, either leaving the one current or taking the one
 * offered"). "Answer trait suggestions" in the Optimize fleet panel, on by default, shown with Starship Legends.
 *  - Ships: the planned ships with an open suggestion. Locked ships are left alone (their suggestion stays open).
 *  - Value of a trait on a warship: the build score (the hull's role, its planned fit) with the trait as a bonus against
 *    the same trait as a malus, halved, in percent of the score. Both are scored in the trait's own place, so the trait
 *    count and the tier stay the same. One twin is scored (the current trait's, else the offered one's); the other
 *    trait's value follows from the score with the offered trait in place.
 *  - A trait the build score doesn't read (under SEEN percent: logistics, crew, loyalty, recovery) is valued from the
 *    table: UNIT percent x the trait's tier factor x its table weight (warship or civilian column, a nudge for the
 *    hull's role, 0 when Starship Legends says the trait does nothing on this ship, loyalty traits 0 without an
 *    officer). A read trait never counts for less than FLOOR of its table value.
 *  - Civilian ships: the table only.
 *  - "Trait weights" in the settings multiplies a trait's value (left out: 1, 0: worth nothing).
 *  - The offered trait is taken when it is worth more than the current one by the margin (MARGIN_MIN percent, or
 *    MARGIN_SHARE of the current trait's value). Otherwise the current trait stays and the suggestion is dismissed.
 *  - Apply presses the suggestion's own buttons; each one is checked again first.
 */
final class JAOTraits {
    /** Sector persistent data key of the panel box (per save; on until the player turns it off). */
    static final String ANSWER = "jao_slAnswer";
    /** Percent of build score one table-valued trait of weight 1 is worth at tier factor 1. */
    static final float UNIT = 0.5f;
    /** Percent of build score under which the score doesn't read a trait. */
    static final float SEEN = 0.01f;
    /** A trait the score reads never counts for less than this share of its table value. */
    static final float FLOOR = 0.25f;
    static final float MARGIN_MIN = 0.02f, MARGIN_SHARE = 0.05f;

    static boolean answer() {
        try {
            Object o = Global.getSector().getPersistentData().get(ANSWER);
            return !(o instanceof Boolean) || (Boolean) o;
        } catch (Throwable t) { return true; }
    }

    /** One suggestion and its answer. */
    static final class Pick {
        final JAOLegends.Offer offer;
        final JAOFleetPlan.ShipPlan ship;
        final JAORole role;
        /** 0 base, 1 with the offered trait, 2 a twin, 3 decided. */
        int phase;
        float sBase = Float.NaN, sOffered = Float.NaN, sTwin = Float.NaN;
        boolean twinOfCurrent;
        float vCurrent, vOffered;
        boolean take;

        Pick(JAOLegends.Offer offer, JAOFleetPlan.ShipPlan ship, JAORole role) { this.offer = offer; this.ship = ship; this.role = role; }
    }

    final JAOFleetPlan fleet;
    final List<Pick> picks = new ArrayList<>();
    /** "Ship (Role): Agile -> Deadly" and "Ship (Role): keeps Agile over Deadly" lines. */
    final List<String> lines = new ArrayList<>();
    boolean done;
    int takes;

    JAOTraits(JAOFleetPlan fleet) {
        this.fleet = fleet;
        for (JAOLegends.Offer o : JAOLegends.offers()) {
            for (JAOFleetPlan.ShipPlan s : fleet.ships) {
                if (s.locked || s.member == null || o.ship == null || !s.member.getId().equals(o.ship.getId())) continue;
                JAORole r = null;
                try { r = s.civilian ? JAORole.CIVILIAN : JAOOptimizer.roleOf(s.member.getHullSpec()); } catch (Throwable ignored) { }
                picks.add(new Pick(o, s, r));
                break;
            }
        }
        if (picks.isEmpty()) done = true;
    }

    String progress() { return "Weighing trait suggestions..."; }

    /** At most one build score per call; true when every suggestion is answered. */
    boolean step(long budgetMs) {
        if (done) return true;
        for (Pick p : picks) {
            if (p.phase >= 3) continue;
            try {
                if (p.role == JAORole.CIVILIAN || p.role == null) { decide(p); continue; }
                ShipVariantAPI v = p.ship.plan != null ? p.ship.plan : fleet.variantOf.apply(p.ship.member);
                java.util.function.Supplier<Float> score = () -> fleet.scoreVariant(p.ship.member, v);
                if (p.phase == 0) {
                    p.sBase = JAOLegends.with(p.offer, p.offer.current, score);
                    p.phase = 1;
                } else if (p.phase == 1) {
                    p.sOffered = JAOLegends.with(p.offer, p.offer.offered, score);
                    p.phase = 2;
                } else {
                    Object twin = JAOLegends.twin(p.offer.current);
                    p.twinOfCurrent = twin != null;
                    if (twin != null) p.sTwin = JAOLegends.with(p.offer, twin, score);
                    else {
                        twin = JAOLegends.twin(p.offer.offered);
                        if (twin != null) p.sTwin = JAOLegends.with(p.offer, twin, score);
                    }
                    decide(p);
                }
                return false;
            } catch (Throwable t) {
                Global.getLogger(JAOTraits.class).warn("Auto Outfitting: couldn't weigh the trait suggestion on " + p.ship.name + "; it is left open", t);
                p.phase = 4;
            }
        }
        done = true;
        return true;
    }

    private void decide(Pick p) {
        JAOLegends.Offer o = p.offer;
        boolean civilian = p.role == JAORole.CIVILIAN || p.role == null;
        boolean officer = false;
        try { officer = p.ship.member.getCaptain() != null && !p.ship.member.getCaptain().isDefault(); } catch (Throwable ignored) { }
        float[] m = civilian ? new float[]{0f, 0f} : modelValues(o.sign, p.sBase, p.sOffered, p.sTwin, p.twinOfCurrent);
        float kc = o.currentRelevant ? table(o.currentId, o.currentTags, p.role, civilian, officer) : 0f;
        float ko = o.offeredRelevant ? table(o.offeredId, o.offeredTags, p.role, civilian, officer) : 0f;
        p.vCurrent = value(o.sign, m[0], o.factor, kc, weight(o.currentId, JAOSettings.traitWeights));
        p.vOffered = value(o.sign, m[1], o.factor, ko, weight(o.offeredId, JAOSettings.traitWeights));
        p.take = take(p.vCurrent, p.vOffered);
        p.phase = 3;
        if (p.take) takes++;
        String who = p.ship.name + (civilian || p.role == null ? "" : " (" + p.role.label + ")");
        lines.add(p.take ? who + ": " + o.currentName + " -> " + o.offeredName : who + ": keeps " + o.currentName + " over " + o.offeredName);
        Global.getLogger(JAOTraits.class).info("Auto Outfitting: trait suggestion on " + p.ship.name + ": " + o.currentId + " " + p.vCurrent + " against " + o.offeredId + " "
                + p.vOffered + " (scores " + p.sBase + ", " + p.sOffered + ", twin " + p.sTwin + ", factor " + o.factor + ") -> " + (p.take ? "take" : "keep"));
    }

    /** Suggestions the plan answers. */
    int answers() {
        int n = 0;
        for (Pick p : picks) if (p.phase == 3) n++;
        return n;
    }

    /** Presses the buttons; {traits changed, suggestions dismissed}. */
    int[] apply() {
        int changed = 0, dismissed = 0;
        for (Pick p : picks) {
            if (p.phase != 3 || !JAOLegends.open(p.offer)) continue;
            if (p.take) {
                if (JAOLegends.accept(p.offer)) {
                    changed++;
                    try { p.ship.member.updateStats(); } catch (Throwable ignored) { }
                    Global.getLogger(JAOTraits.class).info("Auto Outfitting: Optimize fleet: " + p.ship.name + " took " + p.offer.offeredId + " for " + p.offer.currentId);
                }
            } else if (JAOLegends.dismiss(p.offer)) {
                dismissed++;
                Global.getLogger(JAOTraits.class).info("Auto Outfitting: Optimize fleet: " + p.ship.name + " kept " + p.offer.currentId + " over " + p.offer.offeredId);
            }
        }
        return new int[]{changed, dismissed};
    }

    // ---- pure parts (JAOFitCheck) ----

    /**
     * What the build score says the current and the offered trait are worth, in percent of the score with their sign
     * ({current, offered}; 0: not known). base: the ship as it is; offered: the offered trait in place; twin: the
     * current trait's other sign in place (twinOfCurrent), else the offered trait's other sign; NaN: not scored.
     */
    static float[] modelValues(int sign, float base, float offered, float twin, boolean twinOfCurrent) {
        if (Float.isNaN(base) || base <= 0f || Float.isNaN(offered)) return new float[]{0f, 0f};
        float delta = (offered - base) / base * 100f;
        if (Float.isNaN(twin)) return new float[]{0f, delta};
        if (twinOfCurrent) {
            // bonus: (as bonus - as malus) / 2; malus: the same magnitude, negative
            float current = (sign >= 0 ? base - twin : twin - base) / (2f * base) * 100f * (sign >= 0 ? 1f : -1f);
            return new float[]{current, current + delta};
        }
        float off = (sign >= 0 ? offered - twin : twin - offered) / (2f * base) * 100f * (sign >= 0 ? 1f : -1f);
        return new float[]{off - delta, off};
    }

    /**
     * A trait's value in percent of build score: what the score reads (never under FLOOR of the table value), else the
     * table value with the trait's sign; times the player's weight.
     */
    static float value(int sign, float model, float factor, float k, float weight) {
        float tableValue = UNIT * factor * k;
        float v;
        float s = sign >= 0 ? 1f : -1f;
        // the floor only backs a reading that agrees with the trait's sign
        if (Math.abs(model) > SEEN) v = Math.signum(model) == s ? s * Math.max(Math.abs(model), FLOOR * tableValue) : model;
        else v = s * tableValue;
        return v * weight;
    }

    /** The offered trait beats the current one by the margin. */
    static boolean take(float current, float offered) {
        return offered - current > Math.max(MARGIN_MIN, MARGIN_SHARE * Math.abs(current));
    }

    /** The player's weight for a trait type (left out: 1). */
    static float weight(String id, Map<String, Float> weights) {
        Float w = weights == null || id == null ? null : weights.get(id);
        return w == null ? 1f : w;
    }

    /**
     * How much a trait type counts on a hull when the build score doesn't read it: a standard combat trait on a
     * warship is 1. Warship or civilian column, then a nudge for the hull's role by the trait's tags. Loyalty traits
     * count only with an officer aboard.
     */
    static float table(String id, Set<String> tags, JAORole role, boolean civilian, boolean officer) {
        if (id == null) id = "";
        if (tags == null) tags = java.util.Collections.emptySet();
        if (tags.contains("loyalty") && !officer) return 0f;
        float w, c;
        switch (id) {
            case "loyalty": w = 0.5f; c = 0.2f; break;
            case "loyalty_loss": case "loyalty_loss_rugged": w = 0.3f; c = 0.1f; break;
            case "cr_cap": w = 0.8f; c = 0.3f; break;
            case "cr_recovery": w = 0.4f; c = 0.4f; break;
            case "peak_cr_time": w = 0.8f; c = 0.2f; break;
            case "repair": w = 0.5f; c = 0.3f; break;
            case "malfunction": w = 0.4f; c = 0.2f; break;
            case "crew_casualties": w = 0.3f; c = 0.3f; break;
            case "mount_durability": case "emp_resistance": w = 0.5f; c = 0.1f; break;
            case "engine_durability": w = 0.5f; c = 0.3f; break;
            case "recovery_chance": w = 0.5f; c = 0.5f; break;
            case "dmod_effect": w = 0.6f; c = 0.4f; break;
            case "dmod_integrity": w = 0.6f; c = 0.3f; break;
            case "cursed": w = 0.6f; c = 0.3f; break;
            case "phase_mad": w = 0.8f; c = 0.3f; break;
            case "maneuverability": w = 0.6f; c = 0.2f; break;
            case "sensor_strength": w = 0.15f; c = 0.6f; break;
            case "sensor_profile": w = 0.15f; c = 0.8f; break;
            case "cargo_capacity": case "fuel_capacity": w = 0.15f; c = 1f; break;
            case "fuel_efficiency": w = 0.3f; c = 1.2f; break;
            case "supply_upkeep": w = 0.5f; c = 1.2f; break;
            case "salvage": w = 0.3f; c = 1f; break;
            case "survey": w = 0.1f; c = 1f; break;
            case "blockade_runner": w = 0.2f; c = 0.8f; break;
            case "drive_stabilizer": w = 0.2f; c = 1f; break;
            case "command_support": case "nav_support": case "ecm_support": w = 0.6f; c = 1f; break;
            case "pd_range": case "pd_damage": case "overload_time": w = 0.6f; c = 0.2f; break;
            case "turret_rotation": case "weapon_stability": case "missile_guidance": case "vent_rate": case "shield_raise_rate": w = 0.4f; c = 0.1f; break;
            case "ammo_regen": case "ammo_capacity": w = 0.5f; c = 0.1f; break;
            case "system_cooldown": case "system_regen_rate": w = 0.7f; c = 0.2f; break;
            default:
                // a type this table doesn't name (another mod's, a later version's): by its tags
                if (tags.contains("logistical")) { w = 0.2f; c = 0.8f; }
                else if (tags.contains("combat")) { w = 1f; c = 0.2f; }
                else { w = 0.4f; c = 0.4f; }
        }
        if (civilian || role == null || role == JAORole.CIVILIAN) return c;
        float nudge = 1f;
        switch (role) {
            case CARRIER: if (tags.contains("carrier")) nudge = 1.4f; break;
            case BATTLE_CARRIER: if (tags.contains("carrier")) nudge = 1.2f; break;
            case ANCHOR: case BRAWLER: case SUPPORT: if (tags.contains("defense")) nudge = 1.2f; break;
            case MISSILE_BOAT: if (tags.contains("missile")) nudge = 1.3f; else if (tags.contains("attack")) nudge = 1.2f; break;
            case PHASE: if (tags.contains("cloak")) nudge = 1.3f; else if (tags.contains("ppt") || tags.contains("attack")) nudge = 1.2f; break;
            case SKIRMISHER: if (tags.contains("ppt") || id.startsWith("engine") || id.equals("maneuverability")) nudge = 1.3f; break;
            case FLANKER: if (tags.contains("ppt") || tags.contains("attack") || id.equals("maneuverability")) nudge = 1.2f; break;
            default: break;
        }
        return w * nudge;
    }
}
