package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Extra System Reloaded - Oddisz Edition (mod id esr_oddisz) augments (0.5.52). Augments are special items a ship holds
 * in slots (1/2/2/3 by hull size, ESR's LunaLib settings); ESR keeps each ship's list in sector persistent data
 * ("esro_ships") and applies it through its hidden hullmod esro_extra_systems. Installing is free at a friendly market
 * with a spaceport (ESR's Extra Systems bay); removing gives the item back unless ESR's "Removing destroys the augment"
 * is on.
 *  - ESR's own calls (ShipData, Augment, Settings, HullmodSync) are reached through method handles; nothing here names
 *    an ESR class, so the mod loads without ESR.
 *  - The model: stat effects mirror ESR's Augment.applyStats (the numbers are ESR 1.0.0's). The test ship takes the real
 *    member's id, so ESR already applies what the ship has; a planned set adds the missing augments' stats and takes
 *    the removed ones' back off under AO's own modifier ids. Combat-script effects (armor repair, missile reloads,
 *    the range equalizer, the overload cancel) go onto the model ship directly (scriptEffects).
 */
final class JAOEsr {
    static final String MOD_ID = "esr_oddisz";
    static final String OVERLOAD = "esro_overload_damper", NANOLATTICE = "esro_nanolattice", CRYO = "esro_cryo_exchanger",
            TEMPORAL = "esro_temporal_capacitor", PHASE = "esro_phase_coil", PD = "esro_pd_integrator", HANGAR = "esro_hangar_forge",
            MISSILE = "esro_missile_autoforge", VENT = "esro_vent_thrusters", RANGE = "esro_range_equalizer";
    static final String[] IDS = {OVERLOAD, NANOLATTICE, CRYO, TEMPORAL, PHASE, PD, HANGAR, MISSILE, VENT, RANGE};
    /** Modifier id prefix for the planned-set stat changes. */
    static final String MOD_PREFIX = "jao_esr_";
    /**
     * Overload Damper on a shielded ship: the one overload in 30 s it cancels (estimate). 0.5.88: its x0.5 overload time
     * counts through the stats now (JAOModel.OVERLOAD_W), so this is half of the old 0.03.
     */
    static final float OVERLOAD_VALUE = 0.015f;

    private static boolean tried, ok;
    private static MethodHandle shipGet, shipGetOrCreate, getAugments, addAugment, removeAugment, fixQuality, byId, augId,
            canInstallOn, slots, removalDestroys, sync;

    // ------------------------------------------------------------------ upgrade levels (0.5.114)

    /** ESR's hullmod id (ExtraSystemsHullmod.ID): the modifier source its level effects use on a ship's stats. */
    static final String HULLMOD = "esro_extra_systems";
    /**
     * The upgrade ids, read from ESR's Upgrade enum when its calls are reached (a later ESR's new upgrades come along).
     * ESR 1.0.0: durability, weapons, targeting, magazines, flux_grid, defenses, engines, systems, hangars (COMBAT), then
     * logistics, holds, sensors, conditioning (FLEET).
     */
    private static String[] upgradeIds = new String[0];

    /** Hull quality (0.5.116): ESR's multiplier on every upgrade level, bought in steps at a market with Heavy Industry or Orbital Works. */
    static final String QUALITY = "quality";
    /** ESR bills quality with the Durability upgrade's materials (WorkshopDialog.materialsForQuality). */
    private static final String QUALITY_MATERIALS = "durability";
    private static MethodHandle yardQualityStep, setQualityCap, setQualityCostMult, priceQualityCost, dataSetQuality;
    private static boolean qualityOk;

    static String[] upgradeIds() { return upgrades() ? upgradeIds : new String[0]; }
    private static boolean upTried, upOk;
    private static MethodHandle upById, upName, upCategory, upCostWeight, upMaterials, upAppliesTo, upApply, dataGetLevel, dataSetLevel,
            dataGetPaid, dataSetPaid, dataAddInvested, dataGetQuality, dataStartingQuality, setMaxLevel, setOverclockLevels, setStrength, setCostMult,
            priceLevelCost, priceDiscounted, priceRound, pricePower, yardAt, yardDiscount, payBill, payCanAfford, payPay, billCreditsH, billGoodsH,
            receiptValue;
    private static Object methodCredits, methodMaterials;

    private JAOEsr() { }

    /** ESR is enabled and its calls are reachable. */
    static boolean present() {
        if (tried) return ok;
        tried = true;
        try {
            if (!Global.getSettings().getModManager().isModEnabled(MOD_ID)) return ok = false;
            ClassLoader cl = Global.getSettings().getScriptClassLoader();
            Class<?> data = Class.forName("esroddisz.ShipData", true, cl);
            Class<?> aug = Class.forName("esroddisz.augments.Augment", true, cl);
            Class<?> settings = Class.forName("esroddisz.Settings", true, cl);
            Class<?> hullSync = Class.forName("esroddisz.campaign.HullmodSync", true, cl);
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            shipGet = l.findStatic(data, "get", MethodType.methodType(data, FleetMemberAPI.class));
            shipGetOrCreate = l.findStatic(data, "getOrCreate", MethodType.methodType(data, FleetMemberAPI.class));
            getAugments = l.findVirtual(data, "getAugments", MethodType.methodType(List.class));
            addAugment = l.findVirtual(data, "addAugment", MethodType.methodType(void.class, aug));
            removeAugment = l.findVirtual(data, "removeAugment", MethodType.methodType(void.class, aug));
            fixQuality = l.findVirtual(data, "fixQuality", MethodType.methodType(void.class));
            byId = l.findStatic(aug, "byId", MethodType.methodType(aug, String.class));
            augId = l.findVirtual(aug, "getId", MethodType.methodType(String.class));
            canInstallOn = l.findVirtual(aug, "canInstallOn", MethodType.methodType(boolean.class, ShipHullSpecAPI.class, MutableShipStatsAPI.class));
            slots = l.findStatic(settings, "augmentSlots", MethodType.methodType(int.class, ShipAPI.HullSize.class));
            removalDestroys = l.findStatic(settings, "removalDestroysAugment", MethodType.methodType(boolean.class));
            sync = l.findStatic(hullSync, "sync", MethodType.methodType(void.class, FleetMemberAPI.class));
            ok = true;
            Global.getLogger(JAOEsr.class).info("Auto Outfitting: Extra System Reloaded found; augments are placed by Optimize fleet");
        } catch (Throwable t) {
            ok = false;
            Global.getLogger(JAOEsr.class).warn("Auto Outfitting: Extra System Reloaded is enabled but its calls aren't reachable; augments are left alone", t);
        }
        return ok;
    }

    /** The augment ids the ship holds now, in ESR's order (empty without ESR). */
    static Set<String> installed(FleetMemberAPI m) {
        if (m == null || !present()) return Collections.emptySet();
        try {
            Object d = (Object) shipGet.invoke(m);
            if (d == null) return Collections.emptySet();
            Set<String> out = new LinkedHashSet<>();
            for (Object a : (List<?>) (Object) getAugments.invoke(d)) out.add((String) (Object) augId.invoke(a));
            return out;
        } catch (Throwable t) {
            return Collections.emptySet();
        }
    }

    /** Augment slots for this hull size (ESR's setting). */
    static int slots(ShipAPI.HullSize size) {
        try { return Math.max(0, (int) slots.invoke(size)); } catch (Throwable t) { return 0; }
    }

    /** ESR's "Removing destroys the augment" setting (on: installed augments never move). */
    static boolean removalDestroys() {
        try { return (boolean) removalDestroys.invoke(); } catch (Throwable t) { return true; }
    }

    /** ESR's own install requirement (ship system, phase, fighter bays, missile slots). */
    static boolean canInstall(FleetMemberAPI m, String id) {
        try {
            Object a = (Object) byId.invoke(id);
            return a != null && (boolean) canInstallOn.invoke(a, m.getHullSpec(), m.getStats());
        } catch (Throwable t) {
            return false;
        }
    }

    /** Installs an augment the way ESR's bay does (the item is taken by the caller). True only when ESR lists it after. */
    static boolean install(FleetMemberAPI m, String id) {
        try {
            Object a = (Object) byId.invoke(id);
            if (a == null) return false;
            Object d = (Object) shipGetOrCreate.invoke(m);
            fixQuality.invoke(d);
            addAugment.invoke(d, a);
            try { sync.invoke(m); m.updateStats(); } catch (Throwable t) {
                Global.getLogger(JAOEsr.class).warn("Auto Outfitting: " + m.getShipName() + " took " + id + " but its refresh failed; ESR syncs it again", t);
            }
            return installed(m).contains(id);
        } catch (Throwable t) {
            Global.getLogger(JAOEsr.class).error("Auto Outfitting: couldn't install " + id + " on " + m.getShipName(), t);
            // ESR may hold it even though a call failed: then it counts as installed and the item isn't given back
            return installed(m).contains(id);
        }
    }

    /** ESR's own hullmod and owner tag on the ship's current variant (HullmodSync.sync). */
    /** ESR's hullmod and the ship's stats again, after its purchases. */
    static void refresh(FleetMemberAPI m) {
        sync(m);
        try { m.updateStats(); } catch (Throwable t) { Global.getLogger(JAOEsr.class).warn("Auto Outfitting: " + m.getShipName() + "'s stats couldn't be refreshed after its upgrades", t); }
    }

    static void sync(FleetMemberAPI m) {
        try { sync.invoke(m); }
        catch (Throwable t) { Global.getLogger(JAOEsr.class).warn("Auto Outfitting: Extra System Reloaded didn't sync " + m.getShipName(), t); }
    }

    /**
     * Removes an augment the way ESR's bay does; the item goes to this cargo, only once ESR no longer lists it (no copy
     * when the removal didn't happen). Never with ESR's "Removing destroys the augment" on.
     */
    static boolean uninstall(FleetMemberAPI m, String id, CargoAPI cargo) {
        try {
            if (removalDestroys() || !installed(m).contains(id)) return false;
            Object a = (Object) byId.invoke(id);
            Object d = (Object) shipGet.invoke(m);
            if (a == null || d == null) return false;
            removeAugment.invoke(d, a);
            if (installed(m).contains(id)) return false;
            cargo.addSpecial(new SpecialItemData(id, null), 1f);
            sync.invoke(m);
            m.updateStats();
            return true;
        } catch (Throwable t) {
            Global.getLogger(JAOEsr.class).error("Auto Outfitting: couldn't remove " + id + " from " + m.getShipName(), t);
            return false;
        }
    }

    /** Augment items of this id in a cargo. */
    static int count(CargoAPI c, String id) {
        if (c == null) return 0;
        try { return (int) Math.floor(c.getQuantity(CargoAPI.CargoItemType.SPECIAL, new SpecialItemData(id, null)) + 0.001f); } catch (Throwable t) { return 0; }
    }

    /** Takes one item from cargo, else from storage. */
    static boolean take(CargoAPI cargo, CargoAPI storage, String id) {
        SpecialItemData item = new SpecialItemData(id, null);
        if (count(cargo, id) > 0) { cargo.removeItems(CargoAPI.CargoItemType.SPECIAL, item, 1f); return true; }
        if (count(storage, id) > 0) { storage.removeItems(CargoAPI.CargoItemType.SPECIAL, item, 1f); return true; }
        return false;
    }

    static String name(String id) {
        try { return Global.getSettings().getSpecialItemSpec(id).getName(); } catch (Throwable t) { return id; }
    }

    // ------------------------------------------------------------------ upgrade levels

    /** ESR's upgrade-level calls are reachable (Upgrade, ShipData levels, Pricing, Payment, Shipyard). */
    static boolean upgrades() {
        if (upTried) return upOk;
        upTried = true;
        if (!present()) return upOk = false;
        try {
            ClassLoader cl = Global.getSettings().getScriptClassLoader();
            Class<?> up = Class.forName("esroddisz.upgrades.Upgrade", true, cl);
            Class<?> cat = Class.forName("esroddisz.upgrades.Upgrade$Category", true, cl);
            Class<?> data = Class.forName("esroddisz.ShipData", true, cl);
            Class<?> settings = Class.forName("esroddisz.Settings", true, cl);
            Class<?> pricing = Class.forName("esroddisz.Pricing", true, cl);
            Class<?> yard = Class.forName("esroddisz.campaign.Shipyard", true, cl);
            Class<?> pay = Class.forName("esroddisz.campaign.Payment", true, cl);
            Class<?> method = Class.forName("esroddisz.campaign.Payment$Method", true, cl);
            Class<?> bill = Class.forName("esroddisz.campaign.Payment$Bill", true, cl);
            Class<?> receipt = Class.forName("esroddisz.campaign.Payment$Receipt", true, cl);
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            upById = l.findStatic(up, "byId", MethodType.methodType(up, String.class));
            upName = l.findVirtual(up, "getName", MethodType.methodType(String.class));
            upCategory = l.findVirtual(up, "getCategory", MethodType.methodType(cat));
            upCostWeight = l.findVirtual(up, "getCostWeight", MethodType.methodType(float.class));
            upMaterials = l.findVirtual(up, "getMaterials", MethodType.methodType(java.util.Map.class));
            upAppliesTo = l.findVirtual(up, "appliesTo", MethodType.methodType(boolean.class, ShipHullSpecAPI.class, MutableShipStatsAPI.class));
            upApply = l.findVirtual(up, "apply", MethodType.methodType(void.class, MutableShipStatsAPI.class, ShipAPI.HullSize.class, float.class, String.class));
            dataGetLevel = l.findVirtual(data, "getLevel", MethodType.methodType(int.class, up));
            dataSetLevel = l.findVirtual(data, "setLevel", MethodType.methodType(void.class, up, int.class));
            dataGetPaid = l.findVirtual(data, "getPaid", MethodType.methodType(float.class, up));
            dataSetPaid = l.findVirtual(data, "setPaid", MethodType.methodType(void.class, up, float.class));
            dataAddInvested = l.findVirtual(data, "addInvested", MethodType.methodType(void.class, float.class));
            dataGetQuality = l.findVirtual(data, "getQuality", MethodType.methodType(float.class));
            dataStartingQuality = l.findStatic(data, "startingQuality", MethodType.methodType(float.class, String.class));
            setMaxLevel = l.findStatic(settings, "maxLevel", MethodType.methodType(int.class));
            setOverclockLevels = l.findStatic(settings, "overclockLevels", MethodType.methodType(int.class));
            setStrength = l.findStatic(settings, "strength", MethodType.methodType(float.class));
            setCostMult = l.findStatic(settings, "costMult", MethodType.methodType(float.class));
            priceLevelCost = l.findStatic(pricing, "levelCost", MethodType.methodType(float.class, float.class, float.class, int.class, int.class, float.class));
            priceDiscounted = l.findStatic(pricing, "discounted", MethodType.methodType(float.class, float.class, float.class));
            priceRound = l.findStatic(pricing, "round", MethodType.methodType(int.class, float.class));
            pricePower = l.findStatic(pricing, "power", MethodType.methodType(float.class, int.class, int.class, float.class, float.class));
            yardAt = l.findStatic(yard, "at", MethodType.methodType(yard, com.fs.starfarer.api.campaign.econ.MarketAPI.class));
            yardDiscount = l.findVirtual(yard, "getDiscount", MethodType.methodType(float.class));
            payBill = l.findStatic(pay, "bill", MethodType.methodType(bill, method, int.class, java.util.Map.class, boolean.class));
            payCanAfford = l.findStatic(pay, "canAfford", MethodType.methodType(boolean.class, bill, CargoAPI.class, CargoAPI.class));
            payPay = l.findStatic(pay, "pay", MethodType.methodType(receipt, bill, CargoAPI.class, CargoAPI.class));
            billCreditsH = l.findVirtual(bill, "getCredits", MethodType.methodType(int.class));
            billGoodsH = l.findVirtual(bill, "getCommodities", MethodType.methodType(java.util.Map.class));
            receiptValue = l.findVirtual(receipt, "getValue", MethodType.methodType(float.class));
            for (Object m : method.getEnumConstants()) {
                String n = ((Enum<?>) m).name();
                if ("CREDITS".equals(n)) methodCredits = m;
                if ("MATERIALS".equals(n)) methodMaterials = m;
            }
            if (methodCredits == null || methodMaterials == null) throw new IllegalStateException("Payment.Method has no CREDITS or MATERIALS");
            MethodHandle upId = l.findVirtual(up, "getId", MethodType.methodType(String.class));
            List<String> ids = new java.util.ArrayList<>();
            for (Object u : up.getEnumConstants()) {
                String id = (String) upId.invoke(u);
                if (id != null && !id.isEmpty() && upById.invoke(id) == u) ids.add(id);
            }
            if (ids.isEmpty()) throw new IllegalStateException("Upgrade has no entries");
            upgradeIds = ids.toArray(new String[0]);
            upOk = true;
            try {
                yardQualityStep = l.findVirtual(yard, "getQualityStep", MethodType.methodType(float.class));
                setQualityCap = l.findStatic(settings, "qualityCap", MethodType.methodType(float.class));
                setQualityCostMult = l.findStatic(settings, "qualityCostMult", MethodType.methodType(float.class));
                priceQualityCost = l.findStatic(pricing, "qualityCost", MethodType.methodType(float.class, float.class, float.class, float.class, float.class));
                dataSetQuality = l.findVirtual(data, "setQuality", MethodType.methodType(void.class, float.class));
                qualityOk = upById.invoke(QUALITY_MATERIALS) != null;
            } catch (Throwable t) {
                qualityOk = false;
                Global.getLogger(JAOEsr.class).warn("Auto Outfitting: Extra System Reloaded's hull quality calls aren't reachable; hull quality is left alone", t);
            }
            Global.getLogger(JAOEsr.class).info("Auto Outfitting: Extra System Reloaded upgrade levels are reachable; Optimize fleet can buy them");
        } catch (Throwable t) {
            upOk = false;
            Global.getLogger(JAOEsr.class).warn("Auto Outfitting: Extra System Reloaded's upgrade calls aren't reachable; upgrade levels are left alone", t);
        }
        return upOk;
    }

    static String upgradeName(String id) {
        try { Object u = upById.invoke(id); return u == null ? id : (String) upName.invoke(u); } catch (Throwable t) { return id; }
    }

    /** A combat upgrade (ESR's COMBAT category); the fleet ones (logistics, holds, sensors, conditioning) add nothing to a build score. */
    static boolean combatUpgrade(String id) {
        try { Object u = upById.invoke(id); return u != null && "COMBAT".equals(((Enum<?>) upCategory.invoke(u)).name()); } catch (Throwable t) { return false; }
    }

    /** ESR's own rule for the ship (shields or phase for Defenses, a system for Systems, bays for Hangars, and so on). */
    static boolean upgradeApplies(FleetMemberAPI m, String id) {
        try { Object u = upById.invoke(id); return u != null && (boolean) upAppliesTo.invoke(u, m.getHullSpec(), m.getStats()); } catch (Throwable t) { return false; }
    }

    /** The ship's level in this upgrade now (0 without ESR data). */
    static int level(FleetMemberAPI m, String id) {
        try {
            Object d = shipGet.invoke(m);
            Object u = upById.invoke(id);
            return d == null || u == null ? 0 : (int) dataGetLevel.invoke(d, u);
        } catch (Throwable t) { return 0; }
    }

    static int maxLevel() { try { return (int) setMaxLevel.invoke(); } catch (Throwable t) { return 10; } }

    /** The share of an upgrade's full effect a level gives at this hull quality (ESR's Pricing.power: level / maximum x quality x strength). */
    static float power(int level, float quality) {
        try { return (float) pricePower.invoke(level, (int) setMaxLevel.invoke(), quality, (float) setStrength.invoke()); } catch (Throwable t) { return 0f; }
    }
    static int overclockLevels() { try { return (int) setOverclockLevels.invoke(); } catch (Throwable t) { return 0; } }

    /** The ship's hull quality (ESR's multiplier on every upgrade); the roll it would get, when ESR has no record yet. */
    static float quality(FleetMemberAPI m) {
        try {
            Object d = shipGet.invoke(m);
            if (d != null) return (float) dataGetQuality.invoke(d);
            return (float) dataStartingQuality.invoke(m.getId());
        } catch (Throwable t) { return 1f; }
    }

    /** ESR's hull quality calls are reachable. */
    static boolean qualityBuys() { return upgrades() && qualityOk; }

    /** ESR's highest hull quality (Settings.qualityCap). */
    static float qualityCap() { try { return (float) setQualityCap.invoke(); } catch (Throwable t) { return 0f; } }

    /** The hull quality one purchase adds at this market (0: no Heavy Industry or Orbital Works there, ESR's Shipyard.canImproveQuality). */
    static float qualityStep(com.fs.starfarer.api.campaign.econ.MarketAPI market) {
        try { Object y = yardAt.invoke(market); return y == null ? 0f : Math.max(0f, (float) yardQualityStep.invoke(y)); } catch (Throwable t) { return 0f; }
    }

    /** Credits for taking the ship's hull quality from one value to the next at this market (ESR's WorkshopDialog.qualityPrice). */
    static int qualityPrice(FleetMemberAPI m, float from, float to, com.fs.starfarer.api.campaign.econ.MarketAPI market) {
        try {
            float cost = (float) priceQualityCost.invoke(m.getHullSpec().getBaseValue(), from, to - from, (float) setQualityCostMult.invoke());
            float discount = 0f;
            try { Object y = yardAt.invoke(market); if (y != null) discount = (float) yardDiscount.invoke(y); } catch (Throwable ignored) { }
            return (int) priceRound.invoke((float) priceDiscounted.invoke(cost, discount));
        } catch (Throwable t) { return Integer.MAX_VALUE; }
    }

    /** ESR's bill for a hull quality step at this price (credits, or the materials method with Durability's materials). Null when it can't be made. */
    static Object qualityBill(int price, boolean materials) {
        try {
            Object u = upById.invoke(QUALITY_MATERIALS);
            return payBill.invoke(materials ? methodMaterials : methodCredits, price, (java.util.Map<?, ?>) upMaterials.invoke(u), true);
        } catch (Throwable t) { return null; }
    }

    /** 0.5.141: the last buyLevel wrote its level (false: paid, and Extra System Reloaded didn't take the level). */
    static boolean recorded = true;

    /**
     * Buys a hull quality step the way ESR's bay does (improveQuality): pays the bill, sets the quality, records the
     * investment and syncs ESR's hullmod. Returns the bill's value, or -1 when nothing was paid.
     */
    static float buyQuality(FleetMemberAPI m, float to, Object bill, CargoAPI cargo, CargoAPI storage) {
        float paid = -1f;
        try {
            if (bill == null || !qualityOk) return -1f;
            Object d = shipGetOrCreate.invoke(m);
            fixQuality.invoke(d);
            Object receipt = payPay.invoke(bill, cargo, storage);
            if (receipt == null) return -1f;
            float value = (float) receiptValue.invoke(receipt);
            paid = value;
            dataSetQuality.invoke(d, to);
            dataAddInvested.invoke(d, value);
            return value;
        } catch (Throwable t) {
            // 0.5.131: a failure after the payment says what was paid, and the caller counts it as spent
            if (paid >= 0f) {
                Global.getLogger(JAOEsr.class).error("Auto Outfitting: paid " + Math.round(paid) + " for a hull quality step on " + m.getShipName() + " but couldn't record it", t);
                return paid;
            }
            Global.getLogger(JAOEsr.class).error("Auto Outfitting: couldn't improve hull quality on " + m.getShipName(), t);
            return -1f;
        }
    }

    /** Credits for buying level newLevel of this upgrade on the ship at this market (ESR's WorkshopDialog.upgradePrice). */
    static int price(FleetMemberAPI m, String id, int newLevel, com.fs.starfarer.api.campaign.econ.MarketAPI market) {
        try {
            Object u = upById.invoke(id);
            float cost = (float) priceLevelCost.invoke(m.getHullSpec().getBaseValue(), (float) upCostWeight.invoke(u), newLevel, (int) setMaxLevel.invoke(), (float) setCostMult.invoke());
            float discount = 0f;
            try { Object y = yardAt.invoke(market); if (y != null) discount = (float) yardDiscount.invoke(y); } catch (Throwable ignored) { }
            return (int) priceRound.invoke((float) priceDiscounted.invoke(cost, discount));
        } catch (Throwable t) { return Integer.MAX_VALUE; }
    }

    /**
     * ESR's bill for one level at this price: credits only, or ESR's materials method (Payment.bill MATERIALS: no credits,
     * commodities worth 60% of the price split by the upgrade's material weights; an upgrade with no materials gets the
     * credits bill). Null when it can't be made.
     */
    static Object bill(String id, int price, boolean materials) {
        try {
            Object u = upById.invoke(id);
            return payBill.invoke(materials ? methodMaterials : methodCredits, price, (java.util.Map<?, ?>) upMaterials.invoke(u), false);
        } catch (Throwable t) { return null; }
    }

    static int billCredits(Object bill) { try { return (int) billCreditsH.invoke(bill); } catch (Throwable t) { return Integer.MAX_VALUE; } }

    @SuppressWarnings("unchecked")
    static java.util.Map<String, Integer> billGoods(Object bill) {
        try {
            java.util.Map<String, Integer> g = (java.util.Map<String, Integer>) billGoodsH.invoke(bill);
            return g == null ? Collections.emptyMap() : g;
        } catch (Throwable t) { return Collections.emptyMap(); }
    }

    static boolean canPay(Object bill, CargoAPI cargo, CargoAPI storage) {
        try { return (boolean) payCanAfford.invoke(bill, cargo, storage); } catch (Throwable t) { return false; }
    }

    /**
     * Buys one level the way ESR's bay does: pays the bill (credits, or commodities from cargo then storage with the
     * materials method), then records the level, what was paid and the investment. The caller refreshes the ship once its
     * last purchase is made (0.5.137). Returns the bill's value, or -1 when nothing was paid (the level is unchanged then).
     */
    static float buyLevel(FleetMemberAPI m, String id, Object bill, CargoAPI cargo, CargoAPI storage) {
        float paid = -1f;
        try {
            Object u = upById.invoke(id);
            if (u == null || bill == null) return -1f;
            Object d = shipGetOrCreate.invoke(m);
            fixQuality.invoke(d);
            int level = (int) dataGetLevel.invoke(d, u);
            Object receipt = payPay.invoke(bill, cargo, storage);
            if (receipt == null) return -1f;
            float value = (float) receiptValue.invoke(receipt);
            paid = value;
            recorded = false;
            dataSetLevel.invoke(d, u, level + 1);
            recorded = true;
            dataSetPaid.invoke(d, u, (float) dataGetPaid.invoke(d, u) + value);
            dataAddInvested.invoke(d, value);
            return value;
        } catch (Throwable t) {
            if (paid >= 0f) {
                Global.getLogger(JAOEsr.class).error("Auto Outfitting: paid " + Math.round(paid) + " for " + id + " on " + m.getShipName() + " but couldn't record the level", t);
                return paid;
            }
            Global.getLogger(JAOEsr.class).error("Auto Outfitting: couldn't buy " + id + " on " + m.getShipName(), t);
            return -1f;
        }
    }

    /**
     * The test ship at these upgrade levels (id -> level): ESR's hullmod has already applied the ship's own levels under
     * its modifier id, so applying each planned level under the same id replaces them (MutableStat keeps one entry per
     * source). Every level the plan gives the ship is passed in, its own included. quality: the planned hull quality
     * (0: the ship's own).
     */
    static void applyLevels(MutableShipStatsAPI st, ShipAPI.HullSize size, FleetMemberAPI m, java.util.Map<String, Integer> levels, float quality) {
        if (levels == null || levels.isEmpty() || !upgrades()) return;
        try {
            int max = (int) setMaxLevel.invoke();
            float q = quality > 0f ? quality : quality(m), strength = (float) setStrength.invoke();
            for (java.util.Map.Entry<String, Integer> e : levels.entrySet()) {
                Object u = upById.invoke(e.getKey());
                if (u == null || e.getValue() <= 0) continue;
                upApply.invoke(u, st, size, (float) pricePower.invoke(e.getValue(), max, q, strength), HULLMOD);
            }
        } catch (Throwable t) {
            Global.getLogger(JAOEsr.class).warn("Auto Outfitting: couldn't model upgrade levels on " + (m == null ? "a ship" : m.getShipName()), t);
        }
    }

    // ------------------------------------------------------------------ augment fabrication (0.5.126)

    private static boolean fabTried, fabOk;
    private static MethodHandle yardCanFabricate, augFabCost, augMaterials, setAugCostMult, priceAugCost;

    /**
     * ESR's fabrication calls are reachable (WorkshopDialog.fabricate: Shipyard.canFabricate, Augment.getFabricationCost,
     * Settings.augmentCostMult, Pricing.augmentCost, Payment). ESR 1.0.1 makes augments at a functional Orbital Works
     * (its settings.json: orbitalworks, triheavy, hegeheavy) for 250,000 to 350,000 credits each before the yard discount.
     */
    static boolean fabrication() {
        if (fabTried) return fabOk;
        fabTried = true;
        if (!upgrades()) return fabOk = false;
        try {
            ClassLoader cl = Global.getSettings().getScriptClassLoader();
            Class<?> aug = Class.forName("esroddisz.augments.Augment", true, cl);
            Class<?> settings = Class.forName("esroddisz.Settings", true, cl);
            Class<?> pricing = Class.forName("esroddisz.Pricing", true, cl);
            Class<?> yard = Class.forName("esroddisz.campaign.Shipyard", true, cl);
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            yardCanFabricate = l.findVirtual(yard, "canFabricate", MethodType.methodType(boolean.class));
            augFabCost = l.findVirtual(aug, "getFabricationCost", MethodType.methodType(float.class));
            augMaterials = l.findVirtual(aug, "getMaterials", MethodType.methodType(java.util.Map.class));
            setAugCostMult = l.findStatic(settings, "augmentCostMult", MethodType.methodType(float.class));
            priceAugCost = l.findStatic(pricing, "augmentCost", MethodType.methodType(float.class, float.class, float.class));
            fabOk = true;
        } catch (Throwable t) {
            fabOk = false;
            Global.getLogger(JAOEsr.class).warn("Auto Outfitting: Extra System Reloaded's augment fabrication calls aren't reachable; no augments are made", t);
        }
        return fabOk;
    }

    /** ESR makes augments at this market (Shipyard.canFabricate). */
    static boolean canFabricate(com.fs.starfarer.api.campaign.econ.MarketAPI market) {
        if (market == null || !fabrication()) return false;
        try { Object y = yardAt.invoke(market); return y != null && (boolean) yardCanFabricate.invoke(y); } catch (Throwable t) { return false; }
    }

    /** Credits for making this augment at this market (ESR's WorkshopDialog.fabricationPrice). */
    static int fabPrice(String id, com.fs.starfarer.api.campaign.econ.MarketAPI market) {
        try {
            Object a = byId.invoke(id);
            if (a == null) return Integer.MAX_VALUE;
            float cost = (float) priceAugCost.invoke((float) augFabCost.invoke(a), (float) setAugCostMult.invoke());
            float discount = 0f;
            try { Object y = yardAt.invoke(market); if (y != null) discount = (float) yardDiscount.invoke(y); } catch (Throwable ignored) { }
            return (int) priceRound.invoke((float) priceDiscounted.invoke(cost, discount));
        } catch (Throwable t) { return Integer.MAX_VALUE; }
    }

    /**
     * Makes one augment the way ESR's bay does, paid in credits: pays the bill and puts the item in this cargo. False
     * when nothing was paid (no item then).
     */
    static boolean fabricate(String id, int price, CargoAPI cargo, CargoAPI storage) {
        try {
            Object a = byId.invoke(id);
            if (a == null || price <= 0 || price == Integer.MAX_VALUE) return false;
            Object bill = payBill.invoke(methodCredits, price, (java.util.Map<?, ?>) augMaterials.invoke(a), true);
            if (bill == null || !(boolean) payCanAfford.invoke(bill, cargo, storage)) return false;
            Object receipt = payPay.invoke(bill, cargo, storage);
            if (receipt == null) return false;
            cargo.addSpecial(new SpecialItemData(id, null), 1f);
            return true;
        } catch (Throwable t) {
            Global.getLogger(JAOEsr.class).error("Auto Outfitting: couldn't fabricate " + id, t);
            return false;
        }
    }

    // ------------------------------------------------------------------ the model

    /**
     * The test ship's stats for a planned augment set: ESR applies now (the ship's own list), so the augments in want and
     * not in now are added and those in now and not in want are taken back off, under AO's own modifier ids.
     */
    static void applyStats(MutableShipStatsAPI st, Set<String> now, Set<String> want) {
        for (String id : IDS) clear(st, id);
        if (want == null || want.equals(now)) return;
        for (String id : want) if (!now.contains(id)) stats(st, id, true);
        for (String id : now) if (!want.contains(id)) stats(st, id, false);
    }

    private static void clear(MutableShipStatsAPI st, String id) {
        String k = MOD_PREFIX + id;
        st.getOverloadTimeMod().unmodify(k);
        st.getFluxDissipation().unmodify(k);
        st.getVentRateMult().unmodify(k);
        st.getHardFluxDissipationFraction().unmodify(k);
        st.getSystemCooldownBonus().unmodify(k);
        st.getSystemFluxCostBonus().unmodify(k);
        st.getSystemUsesBonus().unmodify(k);
        st.getSystemRegenBonus().unmodify(k);
        st.getPhaseCloakActivationCostBonus().unmodify(k);
        st.getPhaseCloakUpkeepCostBonus().unmodify(k);
        st.getPhaseCloakCooldownBonus().unmodify(k);
        st.getDamageToFighters().unmodify(k);
        st.getDamageToMissiles().unmodify(k);
        st.getNonBeamPDWeaponRangeBonus().unmodify(k);
        st.getBeamPDWeaponRangeBonus().unmodify(k);
        st.getFighterRefitTimeMult().unmodify(k);
        st.getDynamic().getStat("replacement_rate_increase_mult").unmodify(k);
        st.getDynamic().getStat("replacement_rate_decrease_mult").unmodify(k);
        st.getMissileAmmoBonus().unmodify(k);
    }

    /** One augment's stat effects (ESR 1.0.0 Augment.applyStats), added or taken back off. */
    private static void stats(MutableShipStatsAPI st, String id, boolean add) {
        String k = MOD_PREFIX + id;
        float sign = add ? 1f : -1f;
        switch (id) {
            case OVERLOAD: st.getOverloadTimeMod().modifyMult(k, add ? 0.5f : 2f); break;
            case CRYO:
                st.getFluxDissipation().modifyPercent(k, 25f * sign);
                st.getVentRateMult().modifyPercent(k, 25f * sign);
                st.getHardFluxDissipationFraction().modifyFlat(k, 0.25f * sign);
                break;
            case TEMPORAL:
                st.getSystemCooldownBonus().modifyMult(k, add ? 0.5f : 2f);
                st.getSystemFluxCostBonus().modifyMult(k, add ? 0.5f : 2f);
                // +1 charge and +100% charge regen only for systems with charges (ESR's hasSystemCharges)
                if (systemCharges(st)) {
                    st.getSystemUsesBonus().modifyFlat(k, sign);
                    st.getSystemRegenBonus().modifyPercent(k, 100f * sign);
                }
                break;
            case PHASE:
                st.getPhaseCloakActivationCostBonus().modifyMult(k, add ? 0.5f : 2f);
                st.getPhaseCloakUpkeepCostBonus().modifyMult(k, add ? 0.5f : 2f);
                st.getPhaseCloakCooldownBonus().modifyMult(k, add ? 0.5f : 2f);
                break;
            case PD:
                st.getDamageToFighters().modifyPercent(k, 50f * sign);
                st.getDamageToMissiles().modifyPercent(k, 50f * sign);
                st.getNonBeamPDWeaponRangeBonus().modifyFlat(k, 100f * sign);
                st.getBeamPDWeaponRangeBonus().modifyFlat(k, 100f * sign);
                break;
            case HANGAR:
                st.getFighterRefitTimeMult().modifyMult(k, add ? 0.6f : 1f / 0.6f);
                st.getDynamic().getStat("replacement_rate_increase_mult").modifyPercent(k, 100f * sign);
                st.getDynamic().getStat("replacement_rate_decrease_mult").modifyMult(k, add ? 0.5f : 2f);
                break;
            case MISSILE: st.getMissileAmmoBonus().modifyPercent(k, 25f * sign); break;
            case VENT: st.getVentRateMult().modifyPercent(k, 30f * sign); break;
            default: break;
        }
    }

    /** The ship's system has charges: max uses above 0 and below the game's unlimited value (ESR Augment.hasSystemCharges). */
    private static boolean systemCharges(MutableShipStatsAPI st) {
        try {
            String sys = st.getVariant().getHullSpec().getShipSystemId();
            if (sys == null || sys.isEmpty()) return false;
            com.fs.starfarer.api.combat.ShipSystemSpecAPI spec = Global.getSettings().getShipSystemSpec(sys);
            if (spec == null) return false;
            int uses = spec.getMaxUses(st);
            return uses > 0 && uses < Integer.MAX_VALUE;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Combat-script effects on the model ship for the augments it holds: Nanolattice armor repair (2% a second, at most
     * twice the armor a battle), Missile Autoforge reloads (30% of each missile weapon's ammo every 45 s), Fire Control
     * Equalizer (ballistic and energy base range under 800: +200, never past 800), Overload Damper on shielded ships.
     * Not modelled: Point Defense Integrator's small guns acting as point defense, Vent Thrusters' speed while venting.
     */
    static void scriptEffects(JAOModel.Ship s, Set<String> set, float fight) {
        if (set == null || set.isEmpty()) return;
        float f = Math.max(30f, fight);
        if (set.contains(NANOLATTICE)) s.armorRegen += Math.min(0.02f, 2f / f);
        if (set.contains(MISSILE)) {
            float reloads = (float) Math.floor(f / 45f);
            if (reloads > 0f) s.ammoMult *= 1f + 0.3f * reloads;
        }
        if (set.contains(RANGE)) { s.eqAdd = 200f; s.eqCap = 800f; }
        if (set.contains(OVERLOAD) && s.shield) s.extra += OVERLOAD_VALUE;
    }
}
