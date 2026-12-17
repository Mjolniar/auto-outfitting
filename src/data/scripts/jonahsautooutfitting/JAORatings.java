package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShieldAPI.ShieldType;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI.ShipTypeHints;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.combat.WeaponAPI.AIHints;
import com.fs.starfarer.api.combat.WeaponAPI.DerivedWeaponStatsAPI;
import com.fs.starfarer.api.combat.WeaponAPI.WeaponType;
import com.fs.starfarer.api.loading.BeamWeaponSpecAPI;
import com.fs.starfarer.api.loading.FighterWingSpecAPI;
import com.fs.starfarer.api.loading.MissileSpecAPI;
import com.fs.starfarer.api.loading.ProjectileSpecAPI;
import com.fs.starfarer.api.loading.WeaponSpecAPI;
import com.fs.starfarer.api.loading.WingRole;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Numbers for every weapon, wing and hullmod the loaded game has, whatever the mod list (docs/design.md 7b).
 * Built from the live specs the first time a fit needs them after a load, cached until the next load or settings
 * change. The data tables only add to items whose ids are loaded; other mods can add rows to them at the same paths
 * (merged by id), so nothing here is keyed to a particular mod.
 */
public class JAORatings {
    static final String EFFECTS = "data/config/jao_weapon_effects.csv", HULLMODS = "data/config/jao_hullmods.csv", RULES = "data/config/jao_rules.csv", TIERS = "data/config/jao_weapon_tiers.csv", HULLMOD_DAMAGE = "data/config/jao_hullmod_damage.csv", SYSTEMS = "data/config/jao_systems.csv";

    private static final Map<String, JAOModel.W> weapons = new HashMap<>(), wings = new HashMap<>();
    private static Map<String, JSONObject> effects, hullmods;
    private static List<String[]> rules;
    private static Map<String, Float> tiers;
    /** Reference targets per size class: [size][0 shielded, 1 not]. */
    private static JAOModel.Target[][] refs;
    /** Reference wing axes per role (wingRefs). */
    private static float[][] wingRefs;

    /** Drops the cache (after a load or a settings change); the next fit rebuilds it. */
    static void reset() {
        JAOCompat.reset();
        JAOUtility.resetSurvey();
        weapons.clear();
        wings.clear();
        wingRefs = null;
        effects = null;
        hullmods = null;
        rules = null;
        byKind = null;
        tiers = null;
        refs = null;
        JAOOptimizer.resetHaulers();
    }

    // ------------------------------------------------------------------ weapons

    /**
     * 0.5.60: a mod weapon with degenerate stats (0 refire, infinite burst) gave Infinity or NaN figures, and one NaN made
     * every score of a ship NaN (no comparison passes: empty mounts, no hullmods). Such figures count as 0.
     */
    static void finite(JAOModel.W w) {
        if (!Float.isFinite(w.dps)) w.dps = 0f;
        if (!Float.isFinite(w.flux)) w.flux = 0f;
        if (!Float.isFinite(w.hit)) w.hit = 0f;
        if (!Float.isFinite(w.range)) w.range = 0f;
        if (!Float.isFinite(w.pool)) w.pool = 0f;
        if (!Float.isFinite(w.burst)) w.burst = 0f;
        if (!Float.isFinite(w.emp)) w.emp = 0f;
        if (!Float.isFinite(w.burstDps)) w.burstDps = 0f;
        if (!Float.isFinite(w.projSpeed) || w.projSpeed <= 0f) w.projSpeed = 1000f;
        if (!Float.isFinite(w.turnRate)) w.turnRate = 0f;
    }

    static JAOModel.W weapon(WeaponSpecAPI spec) {
        JAOModel.W w = weapons.get(spec.getWeaponId());
        if (w == null) {
            w = makeWeapon(spec);
            finite(w);
            weapons.put(spec.getWeaponId(), w);
        }
        return w;
    }

    private static JAOModel.W makeWeapon(WeaponSpecAPI spec) {
        JAOModel.W w = new JAOModel.W();
        w.id = spec.getWeaponId();
        w.name = spec.getWeaponName();
        w.size = spec.getSize() == null ? 0 : spec.getSize().ordinal();
        w.cls = cls(spec.getType());
        // 0.5.102: the mount type the game's range listeners read (Ballistic Rangefinder: ballistic and hybrid mounts)
        try {
            com.fs.starfarer.api.combat.WeaponAPI.WeaponType mt = spec.getMountType();
            w.mount = mt == com.fs.starfarer.api.combat.WeaponAPI.WeaponType.BALLISTIC ? JAOModel.SLOT_BAL
                    : mt == com.fs.starfarer.api.combat.WeaponAPI.WeaponType.ENERGY ? JAOModel.SLOT_ENE
                    : mt == com.fs.starfarer.api.combat.WeaponAPI.WeaponType.MISSILE ? JAOModel.SLOT_MIS
                    : mt == com.fs.starfarer.api.combat.WeaponAPI.WeaponType.HYBRID ? JAOModel.SLOT_HYB : -1;
        } catch (Throwable ignored) { }
        w.dmg = dmg(spec.getDamageType() == null ? null : spec.getDamageType().name());
        w.beam = spec.isBeam();
        w.soft = w.beam || spec.hasTag("damage_soft_flux");
        w.fragment = spec.hasTag("fragment");
        try { if (spec.getTags() != null && !spec.getTags().isEmpty()) w.tags = new java.util.HashSet<>(spec.getTags()); } catch (Throwable ignored) { }
        w.range = spec.getMaxRange();
        w.noClassMods = spec.getType() == WeaponType.COMPOSITE;
        w.pd = spec.getAIHints().contains(AIHints.PD);
        w.pdOnly = spec.getAIHints().contains(AIHints.PD_ONLY);
        w.pdAlso = spec.getAIHints().contains(AIHints.PD_ALSO);
        w.strike = spec.getAIHints().contains(AIHints.STRIKE);
        w.guided = spec.getAIHints().contains(AIHints.DO_NOT_AIM);
        w.guidedPoor = spec.getAIHints().contains(AIHints.GUIDED_POOR);
        w.fireWhenInefficient = spec.getAIHints().contains(AIHints.FIRE_WHEN_INEFFICIENT);
        w.spread = spec.getMaxSpread();
        w.turnRate = spec.getTurnRate();
        // 0.5.83: seconds per volley (JAOModel.slowPd)
        if (spec instanceof com.fs.starfarer.api.loading.ProjectileWeaponSpecAPI && !w.beam) {
            try {
                com.fs.starfarer.api.loading.ProjectileWeaponSpecAPI ps = (com.fs.starfarer.api.loading.ProjectileWeaponSpecAPI) spec;
                w.cycle = Math.max(0f, ps.getChargeTime()) + Math.max(0f, ps.getRefireDelay()) + Math.max(0, ps.getBurstSize() - 1) * Math.max(0f, ps.getBurstDelay());
                w.shots = ps.getBurstSize();
            } catch (Throwable ignored) { }
        }
        Object proj = spec.getProjectileSpec();
        if (proj instanceof ProjectileSpecAPI) {
            try { w.projSpeed = ((ProjectileSpecAPI) proj).getMoveSpeed(null, null); } catch (Throwable ignored) { }
        }
        if (proj instanceof MissileSpecAPI) {
            // unguided rockets and torpedoes hit friendlies (vanilla gives them MISSILE_FF: Annihilator, Hammer, Reaper,
            // Neutron; guided missiles are NO_FF). The missile spec doesn't expose its collision class, so unguided stands in
            w.ff = !w.guided && !w.guidedPoor;
            try { float v = ((MissileSpecAPI) proj).getHullSpec().getEngineSpec().getMaxSpeed(); if (v > 0f) w.projSpeed = v; } catch (Throwable ignored) { }
            try { w.projHP = ((MissileSpecAPI) proj).getHullSpec().getHitpoints(); } catch (Throwable ignored) { }
        }
        DerivedWeaponStatsAPI d = spec.getDerivedStats();
        if (d != null) {
            // corrections from the weapon evaluation (research weapon_eval/report.txt section d)
            boolean finite = spec.usesAmmo() && spec.getAmmoPerSecond() <= 0f;
            float perShot = d.getDamagePerShot();
            float sub = mirvDamage(spec), projDmg = projectileDamage(spec);
            // linked / dual barrels: the game's damage per shot is the whole volley, armor sees each projectile
            int barrels = sub <= 0f && projDmg > 0f && perShot > 1.5f * projDmg ? Math.max(1, Math.round(perShot / projDmg)) : 1;
            if (finite && w.cls != JAOModel.MIS && d.getFluxPerDam() > 0f) {
                // finite-ammo guns that cost flux (Antimatter Blaster): a gun at its one-minute average, flux paid,
                // not a free missile pool (which made it 20% of all picks)
                float pool = perShot * Math.max(1, spec.getMaxAmmo());
                w.dps = Math.min(2f * d.getDamageOver30Sec(), pool) / 60f;
                w.flux = w.dps * d.getFluxPerDam();
            } else {
                // never above the real fire rate (some guns regenerate ammo faster than they can shoot)
                w.dps = finite ? 0f : d.getDps() > 0f ? Math.min(d.getSustainedDps(), d.getDps()) : d.getSustainedDps();
                // beams with charges (0.5.45, build audit): no more than a charge's damage times charges a second (a burst
                // beam spends one per burst, a continuous one one per second of fire); the game's figure can leave it out
                if (!finite && spec instanceof BeamWeaponSpecAPI && spec.usesAmmo() && spec.getAmmoPerSecond() > 0f) {
                    float perCharge = ((BeamWeaponSpecAPI) spec).isBurstBeam() ? d.getBurstDamage() : d.getDps();
                    float cap = perCharge * spec.getAmmoPerSecond();
                    if (cap > 0f && cap < w.dps) w.dps = cap;
                }
                // recharging charges: the burst they allow (JAOModel.chargedDps)
                if (!finite && spec.usesAmmo() && spec.getAmmoPerSecond() > 0f && d.getDps() > 1.05f * w.dps) {
                    w.burstDps = d.getDps(); w.ammoMax = spec.getMaxAmmo(); w.regen = spec.getAmmoPerSecond();
                }
                w.flux = finite ? 0f : w.dps * d.getFluxPerDam();
                if (finite) {
                    w.pool = (barrels > 1 ? projDmg : perShot) * Math.max(1, spec.getMaxAmmo());
                    // how fast it fires while it has ammo: a fight gets at most this much of the pool per second
                    w.poolRate = Math.max(0f, d.getDps());
                }
            }
            w.burst = d.getBurstDamage();
            w.emp = d.getEmpPerSecond();
            // EMP per point of damage (0.5.42): cycle averages from the game's derived stats
            w.empPerDmg = d.getDps() > 0f ? d.getEmpPerSecond() / d.getDps() : 0f;
            // beams: half the in-burst damage per second (burst beams' cycle average made Tachyon and Phase Lance look
            // four times weaker against armor); MIRVs: each submunition; DEM missiles: their payload beam
            if (spec instanceof BeamWeaponSpecAPI) {
                w.hit = 0.5f * ((BeamWeaponSpecAPI) spec).getDamagePerSecond();
                // several rays share the damage (0.5.45, build audit: Kaleidoscope 5, Strahlhammer and Fauchard 2)
                int rays = 1;
                try { rays = Math.max(1, spec.getTurretFireOffsets().size()); } catch (Throwable ignored) { }
                w.hit /= rays;
            }
            else w.hit = perShot / barrels;
            if (sub > 0f) w.hit = sub;
            float dem = demHit(spec);
            if (dem > 0f) { w.hit = dem; w.soft = true; }
        }
        // rarity score: drop weight, tier, truly unobtainable tags (only used with Prefer rare weapons). Not rare_bp:
        // mods tag most of their weapons with it, which gave 278 of 475 weapons the top score (weapon_eval b)
        float r = Math.max(0f, 1f - Math.min(1f, spec.getRarity())) ;
        r = Math.max(r, spec.getTier() / 3f);
        for (String t : new String[]{"restricted", "omega", "threat", "dweller"}) if (spec.hasTag(t)) r = 1f;
        w.rarity = Math.min(1f, r);
        w.interference = interference(w.id);
        w.crCost = JAOCompat.plagueCost(w.id);
        w.prior = prior(w.id);
        applyEffects(w);
        launcher(w, rulesOf("launches"));
        return w;
    }

    /**
     * 0.5.140: a weapon that launches craft (jao_rules launches: weapon id -> wing id;wings in flight on average): worth
     * that many of the wing, no flux and none of the ship's weapon bonuses (Secrets of the Frontier's Barb and Nettle).
     */
    static void launcher(JAOModel.W w, List<String[]> rows) {
        for (String[] r : rows) {
            if (!r[1].equals(w.id)) continue;
            try {
                String[] p = r[2].split(";");
                FighterWingSpecAPI spec = JAOFleetPlan.wingSpec(p[0].trim());
                if (spec == null) return;
                launches(w, wing(spec), Float.parseFloat(p[1].trim()));
            } catch (Throwable t) {
                Global.getLogger(JAORatings.class).warn("Auto Outfitting: can't read the launches row of " + w.id, t);
            }
            return;
        }
    }

    static void launches(JAOModel.W w, JAOModel.W wing, float wings) {
        w.cls = JAOModel.ENE;
        w.noClassMods = true;
        w.dps = wing.dps * wings;
        w.hit = wing.hit;
        w.dmg = wing.dmg;
        w.pd = wing.pd;
        w.pdOnly = w.pdAlso = w.strike = w.beam = w.soft = w.guided = w.guidedPoor = false;
        w.flux = w.pool = w.poolRate = w.burst = w.burstDps = 0f;
        w.range = Math.max(1000f, wing.range);
        w.homing = true; // the craft fly to the target themselves
        w.ammoMax = w.regen = w.cycle = 0f;
    }

    /** The missile's behavior spec (MIRV, DEM ...), or null. */
    private static JSONObject behavior(WeaponSpecAPI spec) {
        try {
            Object p = spec.getProjectileSpec();
            return p instanceof MissileSpecAPI ? ((MissileSpecAPI) p).getBehaviorJSON() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** A MIRV's submunition damage (Sabot 200 of a 1000 salvo), or 0. */
    static float mirvDamage(WeaponSpecAPI spec) {
        JSONObject b = behavior(spec);
        if (b == null || !"MIRV".equalsIgnoreCase(b.optString("behavior"))) return 0f;
        return (float) b.optDouble("damage", 0);
    }

    /** A DEM missile's armor hit: half its payload beam's damage per second (beam rule), or 0. */
    static float demHit(WeaponSpecAPI spec) {
        JSONObject b = behavior(spec);
        String payload = b == null ? "" : b.optString("payloadWeaponId", "");
        // a MIRV whose warheads are DEM missiles (Hydra, 0.5.45): the warhead carries the payload
        if (payload.isEmpty() && b != null && "MIRV".equalsIgnoreCase(b.optString("behavior"))) {
            try {
                Object w = Global.getSettings().getProjectileSpec(b.optString("projectileSpec", ""));
                JSONObject wb = w instanceof MissileSpecAPI ? ((MissileSpecAPI) w).getBehaviorJSON() : null;
                if (wb != null) payload = wb.optString("payloadWeaponId", "");
            } catch (Throwable ignored) { }
        }
        if (payload.isEmpty()) return 0f;
        try {
            WeaponSpecAPI ps = Global.getSettings().getWeaponSpec(payload);
            return ps instanceof BeamWeaponSpecAPI ? 0.5f * ((BeamWeaponSpecAPI) ps).getDamagePerSecond() : 0f;
        } catch (Throwable t) {
            return 0f;
        }
    }

    /** Damage of one projectile or missile (before the barrel count), or 0. */
    static float projectileDamage(WeaponSpecAPI spec) {
        try {
            Object p = spec.getProjectileSpec();
            if (p instanceof MissileSpecAPI && ((MissileSpecAPI) p).getDamage() != null) return ((MissileSpecAPI) p).getDamage().getBaseDamage();
            if (p instanceof ProjectileSpecAPI && ((ProjectileSpecAPI) p).getDamage() != null) return ((ProjectileSpecAPI) p).getDamage().getBaseDamage();
        } catch (Throwable ignored) { }
        return 0f;
    }

    /** Scripted effects from jao_weapon_effects.csv (when "Value special weapons" is on). */
    private static void applyEffects(JAOModel.W w) {
        JSONObject row = effects().get(w.id);
        if (row == null) return;
        applyEffectRow(w, row);
    }

    /** One jao_weapon_effects.csv row onto a weapon model (also used by the offline checks). */
    static void applyEffectRow(JAOModel.W w, JSONObject row) {
        w.ownedOnly = row.optBoolean("ownedOnly", false) || "TRUE".equalsIgnoreCase(row.optString("ownedOnly"));
        // 0.5.38: limits the game enforces (always on): fragments spent per shot from the ship's Threat fragment swarm,
        // at the weapon's sustained shots per second, and launchers a battle-wide projectile cap lets fire at full rate
        float frag = num(row, "fragmentsPerShot");
        if (frag > 0f && w.hit > 0f && w.dps > 0f && !w.beam) w.fragUse = frag * w.dps / w.hit;
        w.fleetMax = Math.max(0f, num(row, "fleetMax"));
        // 0.5.50: the weapon's script fixes its charge count (RAT's Hyperspatial Javelin 5, Dart 6)
        w.fixedAmmo = "TRUE".equalsIgnoreCase(row.optString("fixedAmmo", "").trim());
        w.phaseOnlyRegen = "TRUE".equalsIgnoreCase(row.optString("phaseOnlyRegen", "").trim());
        // 0.5.66: the script splits each shot into this many pellets (Navarchy of Tania's Nidhogg 15, Garra 5): armor sees
        // the pellet, the damage per second stays the same
        float pellets = num(row, "pellets");
        if (pellets > 1f && !w.beam && w.hit > 0f) w.hit /= pellets;
        if (!JAOSettings.specialWeapons) return;
        // 0.5.50: shots home on the ship's target; ammo reloads faster while the ship is phased
        w.homing = "TRUE".equalsIgnoreCase(row.optString("homing", "").trim());
        float pr = num(row, "phaseRegenMult");
        if (pr > 1f) w.phaseRegen = pr;
        // 0.5.19: share of its listed damage the weapon really deals (Tahlan's Project Silk: the shot is a gas cloud and
        // its chained arcs deal 0.75 of it; Diable's Hexafire: more damage at higher own flux), and its flux cost
        float dm = num(row, "damageMult");
        if (dm > 0f && dm != 1f) {
            w.dps *= dm; w.hit *= dm; w.burst *= dm; w.pool *= dm; w.poolRate *= dm; w.burstDps *= dm;
        }
        float fm = num(row, "fluxMult");
        if (fm > 0f && fm != 1f) w.flux *= fm;
        float sm = num(row, "shieldDamageMult");
        if (sm > 0f) w.shieldMultExtra = sm;
        float shotsPerSec = w.hit > 0f && w.dps > 0f && !w.beam ? w.dps / w.hit : 1f;
        float armorExtra = num(row, "armorExtraPerHit");
        if (armorExtra > 0f) {
            w.armorExtraPerHit = armorExtra;
            // finite missiles spend their extra armor damage with their pool; guns per shot
            w.hitsPerSec = w.pool > 0f ? Math.max(0.05f, w.pool / Math.max(1f, w.hit) / Math.max(30f, JAOSettings.fightSeconds)) : shotsPerSec;
        }
        float arcDmg = num(row, "arcDamage"), chance = num(row, "arcChancePerHullHit"), perSec = num(row, "arcsPerSecond");
        float arcs = perSec > 0f ? perSec : chance * shotsPerSec;
        if (arcDmg > 0f && arcs > 0f) w.arcDps = arcDmg * arcs;
        // arcs' EMP per point of the weapon's damage (0.5.42; EMP-only arcs count too)
        float arcEmp = num(row, "arcEmp");
        if (arcEmp > 0f && arcs > 0f && w.dps > 0f) w.arcEmpPerDmg = arcEmp * arcs / w.dps;
        // softFluxOnShields FALSE turns soft flux off (Dawnstar beams deal hard flux on shields)
        if ("FALSE".equalsIgnoreCase(row.optString("softFluxOnShields", "").trim())) w.soft = false;
        float debuff = num(row, "targetShieldTakenMult");
        if (debuff > 0f) w.shieldDebuff = debuff;
        if ("TRUE".equalsIgnoreCase(row.optString("softFluxOnShields"))) w.soft = true;
        // 0.5.19: extra damage per hit from the weapon's script (explosions, applyDamage, fragments), as a share of the
        // weapon's own damage; beams and weapons without a hit size have none
        float extra = num(row, "extraDamage"), extraRate = num(row, "extraPerSecond");
        if (extra > 0f && w.beam && extraRate > 0f && w.dps > 0f) {
            // beams: extra hits per second of firing (Tahlan's Strahlhammer: one HE explosion per beam per burst)
            w.extraHit = extra;
            w.extraFrac = extra * extraRate / w.dps;
            w.extraDmg = dmg(row.optString("extraType", "").trim().toUpperCase(java.util.Locale.ROOT));
            w.extraShields = "TRUE".equalsIgnoreCase(row.optString("extraOnShields"));
        } else if (extra > 0f && w.hit > 0f && !w.beam) {
            String ch = row.optString("extraChance", "").trim();
            float extraChance = ch.isEmpty() ? 1f : Math.max(0f, Math.min(1f, num(row, "extraChance")));
            // 0.5.38: extra hits per shot (Kinetic Fragments: the 4 fragments flying with the missile, 100 each)
            float hits = num(row, "extraHits");
            w.extraHit = extra;
            w.extraFrac = extra * extraChance * (hits > 0f ? hits : 1f) / w.hit;
            w.extraDmg = dmg(row.optString("extraType", "").trim().toUpperCase(java.util.Locale.ROOT));
            w.extraShields = "TRUE".equalsIgnoreCase(row.optString("extraOnShields"));
        }
        // 0.5.99: extra damage that lowers hull directly, and hit strength against armor past the listed hit
        if (w.extraFrac > 0f && "TRUE".equalsIgnoreCase(row.optString("extraIgnoresArmor", "").trim())) w.extraDirect = true;
        float ah = num(row, "armorHit");
        if (ah > 0f) w.armorHit = ah;
        // 0.5.19: flux the weapon's script puts on its own ship per shot (Tahlan's Project Taffeta), added to its flux/s
        float self = num(row, "selfFluxPerShot");
        if (self > 0f && !w.beam) w.flux += self * shotsPerSec;
    }

    // ------------------------------------------------------------------ fighter wings

    static JAOModel.W wing(FighterWingSpecAPI spec) {
        JAOModel.W w = wings.get(spec.getId());
        if (w == null) {
            w = makeWing(spec);
            wings.put(spec.getId(), w);
        }
        return w;
    }

    /**
     * A wing as one "weapon", always in range (it flies to the target), no flux, worth JAOModel.wingValue: its OP times
     * its quality against the role's reference wing (the Broadsword for fighters, the Dagger for bombers). Interceptors
     * count as point defense, and other wings' PD-capable guns as half; the role drives the fleet's fighter balance
     * (JAOModel.wingRoleFactor).
     */
    private static JAOModel.W makeWing(FighterWingSpecAPI spec) {
        WingRaw r = wingRaw(spec);
        JAOModel.W w = new JAOModel.W();
        w.id = spec.getId();
        w.wing = true;
        w.name = r.name;
        w.range = Math.max(1000f, spec.getRange());
        // range-0 wings stay with the carrier (0.5.60: the 1000 floor above had made JAOModel's home-wing rule dead)
        w.homeWing = spec.getRange() <= 0f;
        w.wingRole = r.role;
        if (spec.getTags() != null) w.wingTags = new java.util.HashSet<>(spec.getTags());
        w.interceptor = r.role == JAOModel.W_INTERCEPTOR;
        w.bomber = r.role == JAOModel.W_BOMBER;
        w.dmg = r.dmg;
        w.hit = r.hit;
        float[] ref = wingRefs()[r.role], axes = r.axes;
        float op = r.op;
        if (r.free) { op = JAOModel.freeWingOp(r.axes, ref); axes = JAOModel.perOp(r.axes, op); }
        w.dps = JAOModel.wingValue(op, axes, ref);
        // 0.5.102: jao_rules wing_value (the role references stay as they are)
        w.dps *= JAOCompat.wingValue(w.id, rules());
        boolean home = spec.getRange() <= 0f || spec.hasTag("stay_in_front_of_ship");
        w.pd = w.interceptor || JAOModel.pdDrone(home, r.role, r.pdShare);
        w.wingPd = w.pd ? 0f : r.pdShare;
        w.rarity = Math.min(1f, Math.max(Math.max(0f, 1f - Math.min(1f, spec.getRarity())), spec.getTier() / 3f));
        w.crCost = JAOCompat.plagueCost(w.id);
        return w;
    }

    /** A wing's numbers before the role reference: JAOModel.wingQuality's axes, damage per hit, main damage type. */
    private static final class WingRaw {
        float[] axes = new float[4];
        float hit, pdShare, op = 10f;
        /** 0 OP: axes are absolute (op 1), priced in makeWing by JAOModel.freeWingOp. */
        boolean free;
        int dmg = JAOModel.EN, role;
        String name;
    }

    /**
     * The wing's weapons, hull and timings through JAOModel.WingParts (the formulas, shared with the offline bench).
     * Wings tagged support or stay_in_front_of_ship (Sarissa, the Gunhead) are support whatever their role column says.
     */
    private static WingRaw wingRaw(FighterWingSpecAPI spec) {
        WingRaw r = new WingRaw();
        WingRole role = spec.getRole();
        boolean staysHome = spec.hasTag("support") || spec.hasTag("stay_in_front_of_ship");
        r.role = staysHome || role == WingRole.SUPPORT ? JAOModel.W_SUPPORT : role == WingRole.BOMBER ? JAOModel.W_BOMBER
                : role == WingRole.INTERCEPTOR ? JAOModel.W_INTERCEPTOR : JAOModel.W_FIGHTER;
        r.name = spec.getId();
        int n = Math.max(1, spec.getNumFighters());
        float refit = Math.max(5f, spec.getRefitTime());
        float cycle = JAOModel.WingParts.cycle(refit);
        float hp = 0f, speed = 200f;
        boolean shield = false;
        JAOModel.WingParts parts = new JAOModel.WingParts();
        ShipVariantAPI v = spec.getVariant();
        if (v != null) {
            for (String slot : v.getFittedWeaponSlots()) {
                WeaponSpecAPI ws = v.getWeaponSpec(slot);
                if (ws == null || ws.getDerivedStats() == null) continue;
                DerivedWeaponStatsAPI d = ws.getDerivedStats();
                Set<AIHints> h = ws.getAIHints();
                boolean finite = ws.usesAmmo() && ws.getAmmoPerSecond() <= 0f;
                JAOModel.W fw = weapon(ws);
                float hits = finite ? JAOModel.payloadReliability(h.contains(AIHints.BOMB), h.contains(AIHints.DO_NOT_AIM), h.contains(AIHints.GUIDED_POOR), fw.projSpeed) : 1f;
                // 0.5.109: the hit makeWeapon works out (barrels, rays, MIRV warheads, DEM payload, effect rows); this used
                // the whole volley of a linked or dual gun
                float hit = fw.hit > 0f ? fw.hit : ws instanceof BeamWeaponSpecAPI ? 0.5f * ((BeamWeaponSpecAPI) ws).getDamagePerSecond() : d.getDamagePerShot();
                boolean pd = h.contains(AIHints.PD) || h.contains(AIHints.PD_ALSO) || h.contains(AIHints.PD_ONLY) || h.contains(AIHints.ANTI_FTR);
                parts.weapon(finite, d.getDamagePerShot(), ws.getMaxAmmo(), cycle, hits, d.getSustainedDps(), d.getEmpPerSecond(), ws.getMaxRange(),
                        hit, dmg(ws.getDamageType() == null ? null : ws.getDamageType().name()), pd);
            }
            if (v.getHullSpec() != null) {
                r.name = v.getHullSpec().getHullName();
                hp = v.getHullSpec().getHitpoints() + 2f * v.getHullSpec().getArmorRating();
                ShieldType st = v.getHullSpec().getShieldType();
                shield = st != null && st != ShieldType.NONE && st != ShieldType.PHASE;
                if (v.getHullSpec().getEngineSpec() != null && v.getHullSpec().getEngineSpec().getMaxSpeed() > 0f) speed = v.getHullSpec().getEngineSpec().getMaxSpeed();
            }
        }
        float o = -1f;
        try { o = spec.getOpCost(null); } catch (Throwable ignored) { }
        if (o > 0f) r.op = o;
        else if (o == 0f) { r.free = true; r.op = 1f; }
        // a 1000-OP gate (Seeker's plague LPCs cost 1008-1012 and their hulls take 1000 off): rated at the OP past it,
        // or the wing's value would dwarf everything on the ship
        if (r.op >= 1000f) r.op = Math.max(1f, r.op % 1000f);
        // 0.5.97: a gate a hullmod lowers to a set price (jao_rules wing_op)
        float gate = JAOCompat.wingOp(spec.getId(), rules());
        if (gate > 0f) { r.op = gate; r.free = false; }
        r.dmg = parts.dmg;
        r.hit = parts.hit();
        r.pdShare = parts.pdShare();
        r.axes = parts.axes(r.role, n, r.op, hp, shield, refit, spec.getRange(), speed);
        return r;
    }

    /**
     * Each role's reference axes: the first JAOModel.WING_REF wing that is loaded, else the 75th percentile of the
     * role's priced wings (not built-in drones: OP 100 or more, or restricted and unsellable).
     */
    static float[][] wingRefs() {
        if (wingRefs != null) return wingRefs;
        float[][] out = new float[4][];
        int[] rank = {99, 99, 99, 99};
        List<List<float[]>> byRole = new ArrayList<>();
        for (int i = 0; i < 4; i++) byRole.add(new ArrayList<>());
        for (FighterWingSpecAPI spec : Global.getSettings().getAllFighterWingSpecs()) {
            try {
                float op = spec.getOpCost(null);
                if (op <= 0f) continue;
                WingRaw r = wingRaw(spec);
                if (op < 100f && !(spec.hasTag("restricted") && spec.hasTag("no_sell"))) byRole.get(r.role).add(r.axes);
                String[] refs = JAOModel.WING_REF[r.role];
                for (int k = 0; k < refs.length && k < rank[r.role]; k++)
                    if (refs[k].equals(spec.getId())) { out[r.role] = r.axes; rank[r.role] = k; }
            } catch (Throwable ignored) { }
        }
        for (int i = 0; i < 4; i++) if (out[i] == null) out[i] = JAOModel.percentile(byRole.get(i), 0.75f);
        wingRefs = out;
        return out;
    }

    // ------------------------------------------------------------------ reference targets

    /** Medians of the loaded combat hulls per size, split into shielded and unshielded (phase counts as unshielded). */
    static JAOModel.Target[][] refs() {
        if (refs != null) return refs;
        List<List<float[]>> rows = new ArrayList<>();
        for (int i = 0; i < 4; i++) rows.add(new ArrayList<>());
        for (ShipHullSpecAPI h : Global.getSettings().getAllShipHullSpecs()) {
            int size = sizeIndex(h.getHullSize());
            int op;
            try { op = h.getOrdnancePoints(null); } catch (Throwable t) { op = 1; }
            if (size < 0 || op <= 0 || h.isCivilianNonCarrier()) continue;
            if (h.getHints().contains(ShipTypeHints.STATION) || h.getHints().contains(ShipTypeHints.MODULE)) continue;
            // 0.5.66: each hull design once; skins and d-hulls are left out (Voidfaring Hubship Start adds 78 skins of one
            // unshielded capital, which moved the capital medians: unshielded weight 0.15 -> 0.27)
            if (!baseHull(h.getHullId(), h.getBaseHullId())) continue;
            boolean shield = h.getShieldType() == ShieldType.FRONT || h.getShieldType() == ShieldType.OMNI;
            float eff = shield && h.getShieldSpec() != null ? h.getShieldSpec().getFluxPerDamageAbsorbed() : 0f;
            float speed = h.getEngineSpec() == null ? 0f : h.getEngineSpec().getMaxSpeed();
            rows.get(size).add(new float[]{h.getArmorRating(), h.getHitpoints(), h.getFluxCapacity(), h.getFluxDissipation(), eff, shield ? 1f : 0f, speed, op, JAOOptimizer.mountWeight(h)});
        }
        float[] threats = threats();
        refs = new JAOModel.Target[4][2];
        for (int s = 0; s < 4; s++) {
            List<float[]> all = rows.get(s);
            int shielded = 0;
            for (float[] r : all) if (r[5] > 0f) shielded++;
            float share = all.isEmpty() ? 0.8f : shielded / (float) all.size();
            for (int k = 0; k < 2; k++) {
                JAOModel.Target t = new JAOModel.Target();
                t.size = s;
                t.armor = median(all, 0, DEFAULT_ARMOR[s]);
                t.hull = median(all, 1, DEFAULT_HULL[s]);
                t.cap = median(all, 2, DEFAULT_HULL[s]);
                t.diss = median(all, 3, DEFAULT_HULL[s] / 16f);
                t.shield = k == 0;
                if (t.shield) {
                    List<float[]> sh = new ArrayList<>();
                    for (float[] r : all) if (r[5] > 0f) sh.add(r);
                    t.shieldEff = median(sh, 4, 0.8f);
                }
                t.weight = k == 0 ? share : 1f - share;
                t.threat = threats[s];
                t.speed = median(all, 6, JAORole.DEFAULT_SPEED[s]);
                t.op = median(all, 7, DEFAULT_OP[s]);
                t.mounts = median(all, 8, DEFAULT_MOUNTS[s]);
                refs[s][k] = t;
            }
        }
        return refs;
    }

    private static final float[] DEFAULT_OP = {50f, 95f, 150f, 300f}, DEFAULT_MOUNTS = {4f, 9f, 15f, 30f};

    /** A base hull (its own base): skins and d-hulls name another hull as their base. */
    static boolean baseHull(String hullId, String baseHullId) {
        return baseHullId == null || baseHullId.isEmpty() || baseHullId.equals(hullId);
    }

    /** Fallback main-battery ranges per size (median of the stock goal loadouts in the 11/02 research dump). */
    static final float[] DEFAULT_THREAT = {660f, 800f, 1000f, 1250f};

    /**
     * Range each size class's main battery fights at in the loaded game: for every stock goal variant, the shortest
     * range in its heaviest non-missile, non-PD weapon group (as the ship AI picks it), with ITU or DTC added; the
     * median per hull size.
     */
    private static float[] threats() {
        float[] out = DEFAULT_THREAT.clone();
        try {
            List<List<Float>> per = new ArrayList<>();
            for (int i = 0; i < 4; i++) per.add(new ArrayList<>());
            float[] itu = {0.1f, 0.2f, 0.4f, 0.6f}, dtc = {0f, 0f, 0.35f, 0.5f};
            for (String id : Global.getSettings().getAllVariantIds()) {
                ShipVariantAPI v = Global.getSettings().getVariant(id);
                if (v == null || !v.isGoalVariant() || v.getHullSpec() == null) continue;
                int size = sizeIndex(v.getHullSpec().getHullSize());
                if (size < 0) continue;
                Map<String, float[]> groups = new HashMap<>();
                for (String slot : v.getFittedWeaponSlots()) {
                    WeaponSpecAPI w = v.getWeaponSpec(slot);
                    if (w == null || w.getType() == WeaponType.MISSILE || w.getType() == WeaponType.DECORATIVE
                            || w.getAIHints().contains(AIHints.PD) || w.getMaxRange() <= 0f) continue;
                    float wt = w.getSize() == null ? 1f : w.getSize().ordinal() == 0 ? 1f : w.getSize().ordinal() == 1 ? 3f : 7f;
                    float[] g = groups.computeIfAbsent(w.getWeaponId(), k -> new float[]{0f, w.getMaxRange()});
                    g[0] += wt;
                }
                float best = -1f, range = 0f;
                for (float[] g : groups.values()) if (g[0] > best) { best = g[0]; range = g[1]; }
                if (best < 0f) continue;
                float bonus = v.hasHullMod("targetingunit") ? itu[size] : v.hasHullMod("dedicated_targeting_core") ? dtc[size] : 0f;
                per.get(size).add(range * (1f + bonus));
            }
            for (int s = 0; s < 4; s++) {
                List<Float> l = per.get(s);
                if (l.size() < 5) continue;
                Collections.sort(l);
                out[s] = l.get(l.size() / 2);
            }
        } catch (Throwable t) {
            Global.getLogger(JAORatings.class).warn("Auto Outfitting: couldn't measure enemy ranges; using defaults", t);
        }
        Global.getLogger(JAORatings.class).info("Auto Outfitting: enemy main-battery ranges by size " + java.util.Arrays.toString(out));
        return out;
    }

    static final float[] DEFAULT_ARMOR = {300f, 500f, 1000f, 1500f}, DEFAULT_HULL = {1750f, 4500f, 8000f, 18000f};
    /** Who a ship of each size mostly fights: weights over frigate/destroyer/cruiser/capital targets. */
    static final float[][] TARGET_MIX = {{0.35f, 0.35f, 0.2f, 0.1f}, {0.25f, 0.35f, 0.25f, 0.15f}, {0.15f, 0.3f, 0.35f, 0.2f}, {0.1f, 0.2f, 0.35f, 0.35f}};

    /** Targets for a ship of this size and style. Anti-armor fights only the armored ones (cruisers and capitals). */
    static JAOModel.Target[] targets(int ownSize, JAOStyle style) {
        return targets(TARGET_MIX[Math.max(0, Math.min(3, ownSize))], style);
    }

    /** Targets weighted by mix (frigate, destroyer, cruiser, capital), e.g. a role's. */
    static JAOModel.Target[] targets(float[] mix, JAOStyle style) {
        JAOModel.Target[][] r = refs();
        List<JAOModel.Target> out = new ArrayList<>();
        for (int s = 0; s < 4; s++) {
            if (style == JAOStyle.ANTI_ARMOR && s < 2) continue;
            for (int k = 0; k < 2; k++) {
                JAOModel.Target t = r[s][k];
                if (t.weight <= 0f) continue;
                JAOModel.Target c = new JAOModel.Target();
                c.size = t.size; c.armor = t.armor; c.hull = t.hull; c.cap = t.cap; c.diss = t.diss; c.shield = t.shield;
                c.shieldEff = t.shieldEff;
                c.threat = t.threat;
                c.speed = t.speed;
                c.weight = mix[s] * t.weight;
                out.add(c);
            }
        }
        return out.toArray(new JAOModel.Target[0]);
    }

    // ------------------------------------------------------------------ tables

    static Map<String, JSONObject> effects() {
        if (effects == null) effects = merged("weaponId", EFFECTS);
        return effects;
    }

    private static Map<String, JSONObject> hullmodDamage;

    /** Hullmods that deal damage by themselves (jao_hullmod_damage.csv, 0.5.40). */
    static Map<String, JSONObject> hullmodDamage() {
        if (hullmodDamage == null) hullmodDamage = merged("hullmodId", HULLMOD_DAMAGE);
        return hullmodDamage;
    }

    /** One jao_hullmod_damage.csv row for a hull size (0-3) and s-mod state; null when it deals nothing. */
    static JAOModel.HullmodWeapon hullmodWeapon(String id, JSONObject row, int size, boolean smod) {
        JAOModel.HullmodWeapon h = new JAOModel.HullmodWeapon();
        h.id = id;
        h.kind = "onHits".equalsIgnoreCase(row.optString("kind", "").trim()) ? JAOModel.HW_ON_HITS : JAOModel.HW_TIMED;
        h.rate = bySize(row.optString("rate", ""), size);
        if (smod) { float m = num(row, "smodRateMult"); if (m > 0f) h.rate *= m; }
        h.dmg = bySize(row.optString("damage", ""), size);
        h.dmgType = dmg(row.optString("damageType", "ENERGY").trim().toUpperCase(java.util.Locale.ROOT));
        h.emp = h.dmg * num(row, "empPerDamage");
        float r = num(row, "range");
        if (r > 0f) h.range = r;
        h.fluxPerDmg = num(row, "fluxPerDamage");
        h.pd = "TRUE".equalsIgnoreCase(row.optString("pd", "").trim());
        if (num(row, "refire") > 0f) h.refire = num(row, "refire");
        if (num(row, "misfire") > 0f) h.misfire = num(row, "misfire");
        if (num(row, "minWeight") > 0f) h.minWeight = num(row, "minWeight");
        if (num(row, "maxWeight") > 0f) h.maxWeight = num(row, "maxWeight");
        if (num(row, "window") > 0f) h.window = num(row, "window");
        if (num(row, "recent") > 0f) h.recent = num(row, "recent");
        return h.dmg > 0f && (h.rate > 0f || h.kind == JAOModel.HW_ON_HITS) ? h : null;
    }

    /** "75" or "1;2;3;4" (frigate;destroyer;cruiser;capital). */
    static float bySize(String v, int size) {
        String[] p = v.trim().split(";");
        String x = p.length >= 4 ? p[Math.max(0, Math.min(3, size))] : p[0];
        try { return Float.parseFloat(x.trim()); } catch (NumberFormatException e) { return 0f; }
    }

    static Map<String, JSONObject> hullmods() {
        if (hullmods == null) hullmods = merged("id", HULLMODS);
        return hullmods;
    }

    /**
     * Rows of jao_rules.csv: {kind, id, value}. Read straight from this mod's file (loadCSV), not merged: the merged read
     * keys rows by its id column, and since the mod's folder name doesn't contain its id the game didn't take the file
     * as the mod's own and kept only the last row of each kind. Until 0.5.5 every rule kind had one row: the Guru's
     * plague-only bays lost to the Maquech row under them (user 11/05: Optimize fleet still put Daggers on the Gurus).
     */
    /**
     * The community's AI rating of a weapon as a value multiplier (jao_weapon_tiers.csv, Grievous69's 0.98a tier lists;
     * 0.5.11, the user asked for builds as good as the experts'): B is 1, each tier step about 2% (S- 1.05, A 1.03, C 0.97,
     * D 0.94). It only decides near-ties: the model rated an LR PD laser within 1% of a Burst PD laser, where every
     * expert build takes the Burst PD. 1 for weapons without a row or with the setting off.
     */
    static float prior(String id) {
        if (!JAOSettings.communityTiers || id == null) return 1f;
        if (tiers == null) {
            tiers = new HashMap<>();
            try {
                JSONArray a = Global.getSettings().getMergedSpreadsheetDataForMod("id", TIERS, JAOSettings.MOD);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    String wid = o.optString("id", "").trim();
                    if (wid.isEmpty() || wid.startsWith("#")) continue;
                    float s = JAOModel.tierScore(o.optString("tier", ""));
                    if (s > 0f) tiers.put(wid, JAOModel.tierPrior(s));
                }
                Global.getLogger(JAORatings.class).info("Auto Outfitting: " + tiers.size() + " community weapon ratings");
            } catch (Throwable e) {
                Global.getLogger(JAORatings.class).warn("Auto Outfitting: can't read " + TIERS, e);
            }
        }
        Float f = tiers.get(id);
        return f == null ? 1f : f;
    }

    private static List<String[]> systems;

    /** jao_systems.csv rows {systemId, affects, mult, uptime} (0.5.44): several rows per system. */
    static List<String[]> systems() {
        if (systems != null) return systems;
        systems = new ArrayList<>();
        try {
            JSONArray a = Global.getSettings().loadCSV(SYSTEMS, JAOSettings.MOD);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String id = o.optString("systemId", "").trim();
                if (id.isEmpty() || id.startsWith("#")) continue;
                systems.add(new String[]{id, o.optString("affects", "").trim(), o.optString("mult", "").trim(), o.optString("uptime", "").trim()});
            }
        } catch (Throwable t) {
            Global.getLogger(JAORatings.class).warn("Auto Outfitting: can't read " + SYSTEMS, t);
        }
        return systems;
    }

    /** 0.5.129: the rows by kind (a fit scanned every row several times for each hullmod set it scored). */
    private static volatile Map<String, List<String[]>> byKind;

    static Map<String, List<String[]>> indexByKind(List<String[]> rows) {
        Map<String, List<String[]>> m = new java.util.HashMap<>();
        for (String[] r : rows) m.computeIfAbsent(r[0], k -> new ArrayList<>()).add(r);
        return m;
    }

    /** 0.5.129: the rows of one kind, in file order. */
    static List<String[]> rulesOf(String kind) {
        Map<String, List<String[]>> m = byKind;
        if (m == null) {
            m = indexByKind(rules());
            byKind = m;
        }
        List<String[]> l = m.get(kind);
        return l == null ? java.util.Collections.<String[]>emptyList() : l;
    }

    static List<String[]> rules() {
        if (rules != null) return rules;
        rules = new ArrayList<>();
        Map<String, Integer> kinds = new java.util.TreeMap<>();
        try {
            JSONArray a = Global.getSettings().loadCSV(RULES, JAOSettings.MOD);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String kind = o.optString("kind", "").trim();
                if (kind.isEmpty() || kind.startsWith("#")) continue;
                rules.add(new String[]{kind, o.optString("id", "").trim(), o.optString("value", "").trim()});
                kinds.merge(kind, 1, Integer::sum);
            }
            Global.getLogger(JAORatings.class).info("Auto Outfitting: " + rules.size() + " rules " + kinds);
        } catch (Throwable t) {
            Global.getLogger(JAORatings.class).warn("Auto Outfitting: can't read " + RULES, t);
        }
        return rules;
    }

    /**
     * jao_rules interference rows: WEAK / MILD / STRONG = 20 / 40 / 80 dissipation per other interference weapon; any
     * other weapon a mod lists in MagicLib's modSettings (JAOCompat) too.
     */
    static float interference(String weaponId) {
        for (String[] r : rules()) {
            if (!r[0].equals("interference") || !glob(r[1], weaponId)) continue;
            return "STRONG".equalsIgnoreCase(r[2]) ? 80f : "MILD".equalsIgnoreCase(r[2]) ? 40f : 20f;
        }
        return JAOCompat.interference(weaponId);
    }

    /** jao_rules "role" override for a hull (id or pattern; the base hull counts too). */
    static JAORole roleOverride(String hullId, String baseHullId) {
        for (String[] r : rules()) {
            if (!r[0].equals("role")) continue;
            if (glob(r[1], hullId) || (baseHullId != null && glob(r[1], baseHullId))) { JAORole role = JAORole.named(r[2]); if (role != null) return role; }
        }
        return null;
    }

    /** Ids (or prefix/suffix patterns with *) listed under kind. */
    static boolean ruleMatches(String kind, String id) {
        for (String[] r : rulesOf(kind)) if (glob(r[1], id)) return true;
        return false;
    }

    static Set<String> skipSlots(String hullId, String baseHullId) {
        Set<String> out = new HashSet<>();
        for (String[] r : rules()) {
            if (!r[0].equals("skip_slots") || !(r[1].equals(hullId) || r[1].equals(baseHullId))) continue;
            for (String s : r[2].split(";")) if (!s.trim().isEmpty()) out.add(s.trim());
        }
        return out;
    }

    static boolean glob(String pattern, String id) {
        if (pattern.isEmpty() || id == null) return false;
        if (!pattern.contains("*")) return pattern.equals(id);
        String[] parts = pattern.split("\\*", -1);
        int pos = 0;
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p.isEmpty()) continue;
            int at = id.indexOf(p, pos);
            if (at < 0 || (i == 0 && at != 0)) return false;
            pos = at + p.length();
        }
        return parts[parts.length - 1].isEmpty() || id.endsWith(parts[parts.length - 1]);
    }

    private static Map<String, JSONObject> merged(String idColumn, String path) {
        Map<String, JSONObject> m = new HashMap<>();
        try {
            JSONArray a = Global.getSettings().getMergedSpreadsheetDataForMod(idColumn, path, JAOSettings.MOD);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String id = o.optString(idColumn, "").trim();
                if (!id.isEmpty() && !id.startsWith("#")) m.put(id, o);
            }
        } catch (Throwable t) {
            Global.getLogger(JAORatings.class).warn("Auto Outfitting: can't read " + path, t);
        }
        return Collections.unmodifiableMap(m);
    }

    // ------------------------------------------------------------------ helpers

    static int cls(WeaponType t) {
        if (t == WeaponType.ENERGY || t == WeaponType.SYNERGY) return JAOModel.ENE;
        if (t == WeaponType.MISSILE) return JAOModel.MIS;
        return JAOModel.BAL;
    }

    static int dmg(String type) {
        if ("KINETIC".equals(type)) return JAOModel.KIN;
        if ("HIGH_EXPLOSIVE".equals(type)) return JAOModel.HE;
        if ("FRAGMENTATION".equals(type)) return JAOModel.FRAG;
        return JAOModel.EN;
    }

    static int sizeIndex(HullSize s) {
        if (s == HullSize.FRIGATE) return 0;
        if (s == HullSize.DESTROYER) return 1;
        if (s == HullSize.CRUISER) return 2;
        if (s == HullSize.CAPITAL_SHIP) return 3;
        return -1;
    }

    static float num(JSONObject o, String key) {
        String v = o.optString(key, "").trim();
        if (v.isEmpty()) return 0f;
        try { return Float.parseFloat(v); } catch (NumberFormatException e) { return 0f; }
    }

    private static float median(List<float[]> rows, int col, float def) {
        if (rows.isEmpty()) return def;
        float[] v = new float[rows.size()];
        for (int i = 0; i < v.length; i++) v[i] = rows.get(i)[col];
        java.util.Arrays.sort(v);
        return v[v.length / 2];
    }
}
