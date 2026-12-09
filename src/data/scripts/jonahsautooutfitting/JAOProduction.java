package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionProductionAPI;
import com.fs.starfarer.api.campaign.FactionProductionAPI.ProductionItemType;

import java.util.Map;

/**
 * Which production the fleet order goes to: Ashes of the Domain's (JAOAotdProduction) when Vaults of Knowledge is
 * enabled, since it replaces the game's custom production screen; otherwise the game's own custom production. Decided
 * at run time, so the mod works with or without AoTD. If AoTD is enabled but its production can't be used (a changed
 * version), the game's own is used and the order panel says why (problem).
 */
final class JAOProduction {
    static final String AOTD_ID = "aotd_vok";
    private static Boolean aotd;
    static String problem;

    private JAOProduction() { }

    static boolean aotd() {
        if (aotd == null) {
            boolean on = false;
            try {
                if (Global.getSettings().getModManager().isModEnabled(AOTD_ID)) {
                    JAOAotdProduction.probe();
                    on = true;
                }
            } catch (Throwable t) {
                problem = "Ashes of the Domain's production couldn't be used (see starsector.log), so this goes to the game's own "
                        + "custom production, which AoTD's screen doesn't show";
                Global.getLogger(JAOProduction.class).warn("Auto Outfitting: AoTD production not usable; using the game's custom production", t);
            }
            aotd = on;
        }
        return aotd;
    }

    /** What one unit costs through the production in use; 0 when it can't be ordered there. */
    static int unitCost(FactionProductionAPI prod, boolean wing, String id) {
        try {
            if (aotd()) return JAOAotdProduction.unitCost(wing, id);
            return prod.getUnitCost(wing ? ProductionItemType.FIGHTER : ProductionItemType.WEAPON, id);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Adds the units still to come from AoTD orders (the game's own queue is counted by the planner either way). */
    static void addIncoming(Map<String, Integer> weapons, Map<String, Integer> wings) {
        if (!aotd()) return;
        try {
            JAOAotdProduction.addIncoming(weapons, wings);
        } catch (Throwable t) {
            Global.getLogger(JAOProduction.class).warn("Auto Outfitting: couldn't read AoTD's production orders", t);
        }
    }

    /** 0.5.91: special items (Tenebrium Cells) one unit takes through AoTD's production; empty without AoTD or when none. */
    static Map<String, Integer> specialPerUnit(boolean wing, String id) {
        if (!aotd()) return new java.util.TreeMap<>();
        try {
            return JAOAotdProduction.specialPerUnit(wing, id);
        } catch (Throwable t) {
            return new java.util.TreeMap<>();
        }
    }

    /** 0.5.91: special items in your colonies' storages that open AoTD orders don't wait for; empty without AoTD. */
    static Map<String, Integer> specialFree() {
        if (!aotd()) return new java.util.TreeMap<>();
        try {
            return JAOAotdProduction.specialFree();
        } catch (Throwable t) {
            Global.getLogger(JAOProduction.class).warn("Auto Outfitting: couldn't count the items AoTD's production uses", t);
            return new java.util.TreeMap<>();
        }
    }

    /**
     * 0.5.91: units the free items cover (Integer.MAX_VALUE when the item needs none). Pure, for checks.
     */
    static int unitsCovered(Map<String, Integer> perUnit, Map<String, Integer> free) {
        int n = Integer.MAX_VALUE;
        for (Map.Entry<String, Integer> e : perUnit.entrySet()) {
            if (e.getValue() == null || e.getValue() <= 0) continue;
            n = Math.min(n, free.getOrDefault(e.getKey(), 0) / e.getValue());
        }
        return n;
    }

    static String specialName(String id) {
        try { return Global.getSettings().getSpecialItemSpec(id).getName(); } catch (Throwable t) { return id; }
    }

    /** One AoTD order (aotd() only). Returns the units ordered; throws if AoTD refused it. */
    static int orderAotd(Map<String, Integer> weapons, Map<String, Integer> wings) {
        return JAOAotdProduction.order(weapons, wings);
    }

    // ------------------------------------------------------------------ what AoTD's orders take from your colonies

    /** Auto Colonies: from 0.2.39.0 its Special project supply plans producers for what AoTD's production orders take. */
    /** Auto Colonies by its mod id: the new one, then the one it had before. */
    static final String[] CM_IDS = { "auto_colonies", "jonah_tweaks" };

    /** AoTD only: commodity id -> units these items take from your colonies; empty without AoTD or if it can't be read. */
    static Map<String, Integer> resources(Map<String, Integer> weapons, Map<String, Integer> wings) {
        if (!aotd()) return new java.util.TreeMap<>();
        try {
            return JAOAotdProduction.resources(weapons, wings);
        } catch (Throwable t) {
            Global.getLogger(JAOProduction.class).warn("Auto Outfitting: couldn't read what AoTD's production takes", t);
            return new java.util.TreeMap<>();
        }
    }

    // ------------------------------------------------------------------ Random Assortment of Things' settlement

    static final String RAT_ID = "assortment_of_things";
    private static Boolean rat;

    /** A Frontiers settlement that takes weapon orders (JAORatSettlement.info): its budget and prices. */
    static final class Settlement {
        String name;
        int budget, maxBudget, perMonth;
        float costMult;
        /** An empty order at the settlement's prices (unitCost). */
        FactionProductionAPI pricing;
        private final Map<String, Integer> costs = new java.util.HashMap<>();

        /** What one unit costs at the settlement; 0 when it can't be priced. */
        int unitCost(boolean wing, String id) {
            return costs.computeIfAbsent((wing ? "f:" : "w:") + id, k -> {
                try { return pricing.getUnitCost(wing ? ProductionItemType.FIGHTER : ProductionItemType.WEAPON, id); }
                catch (Throwable t) { return 0; }
            });
        }

        /** RAT's delivery time for an order of this cost: 120 days at the full budget, 10 to 60. */
        int days(int cost) {
            float d = 120f * cost / Math.max(1, maxBudget);
            return Math.round(Math.max(10f, Math.min(60f, d)));
        }

        String extraPct() { return Math.round((costMult - 1f) * 100f) + "%"; }
    }

    /** RAT is enabled and its settlement classes are what this was built against (checked once). */
    static boolean ratLoaded() {
        if (rat == null) {
            boolean on = false;
            try {
                if (Global.getSettings().getModManager().isModEnabled(RAT_ID)) {
                    JAORatSettlement.probe();
                    on = true;
                }
            } catch (Throwable t) {
                Global.getLogger(JAOProduction.class).warn("Auto Outfitting: Random Assortment of Things' settlement couldn't be read; settlement orders off", t);
            }
            rat = on;
        }
        return rat;
    }

    /** The settlement that takes this order's weapons: null without RAT, with the setting off, or with no settlement with Ordnance Manufacturing. */
    static Settlement settlement() {
        if (!JAOSettings.ratSettlement || !ratLoaded()) return null;
        try {
            return JAORatSettlement.info();
        } catch (Throwable t) {
            Global.getLogger(JAOProduction.class).warn("Auto Outfitting: couldn't read RAT's settlement", t);
            return null;
        }
    }

    /** Adds the settlement's storage and its open orders to owned stock (RAT only; counted is the markets already counted). */
    static void addSettlementStock(Map<String, Integer> weapons, Map<String, Integer> wings, java.util.Set<com.fs.starfarer.api.campaign.econ.MarketAPI> counted) {
        if (!ratLoaded()) return;
        try {
            JAORatSettlement.addStock(weapons, wings, counted);
        } catch (Throwable t) {
            Global.getLogger(JAOProduction.class).warn("Auto Outfitting: couldn't read RAT's settlement storage or orders", t);
        }
    }

    /** One settlement order. Returns {units, credits}; throws if the settlement refused it. */
    static int[] orderSettlement(Map<String, Integer> weapons, Map<String, Integer> wings) {
        return JAORatSettlement.order(weapons, wings);
    }

    /** AoTD only: what all its production orders still wait for. */
    static Map<String, Integer> outstanding() {
        if (!aotd()) return new java.util.TreeMap<>();
        try {
            return JAOAotdProduction.outstanding();
        } catch (Throwable t) {
            return new java.util.TreeMap<>();
        }
    }

    /** Your colonies whose industries make this commodity. */
    static java.util.List<String> makers(String commodityId) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (com.fs.starfarer.api.campaign.econ.MarketAPI m : com.fs.starfarer.api.util.Misc.getPlayerMarkets(false)) {
            for (com.fs.starfarer.api.campaign.econ.Industry ind : m.getIndustries()) {
                try {
                    com.fs.starfarer.api.campaign.econ.MutableCommodityQuantity q = ind.getSupply(commodityId);
                    if (q != null && q.getQuantity().getModifiedInt() > 0) { out.add(m.getName()); break; }
                } catch (Throwable ignored) { }
            }
        }
        return out;
    }

    /** The goods in need that no colony of yours makes (AoTD's order waits for them). */
    static java.util.List<String> unmade(Map<String, Integer> need) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String c : need.keySet()) if (makers(c).isEmpty()) out.add(c);
        return out;
    }

    /** "24 Heavy Armaments (Hot Springs makes it), 8 Electronic Components (no colony makes it)". */
    static String describe(Map<String, Integer> need) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : need.entrySet()) {
            java.util.List<String> who = makers(e.getKey());
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getValue()).append(' ').append(commodityName(e.getKey())).append(who.isEmpty() ? " (no colony makes it)"
                    : who.size() == 1 ? " (" + who.get(0) + " makes it)" : " (" + who.size() + " colonies make it)");
        }
        return sb.toString();
    }

    static String commodityName(String id) {
        try { return Global.getSettings().getCommoditySpec(id).getName(); } catch (Throwable t) { return id; }
    }

    /**
     * Auto Colonies 0.2.39.0 or later is enabled: its Special project supply (Settings, Items and AI cores) reads
     * AoTD's open production orders and plans a producer for every good no colony of yours makes, and its surplus
     * investment keeps back what the orders still owe. Found by mod id and version, so neither mod needs the other.
     */
    static boolean colonyManagerSupplies() {
        try {
            String cm = null;
            for (String id : CM_IDS) if (cm == null && Global.getSettings().getModManager().isModEnabled(id)) cm = id;
            if (cm == null) return false;
            String v = Global.getSettings().getModManager().getModSpec(cm).getVersion().replaceFirst("^[^0-9]+", "");
            String[] p = v.split("[^0-9]+");
            // Auto Colonies numbers with a leading 0 since 2026-11-11 (2.45.2 became 0.2.45.2, then 0.3.0.0): skip it
            int at = p.length >= 3 && "0".equals(p[0]) ? 1 : 0;
            int major = Integer.parseInt(p[at]), minor = p.length > at + 1 ? Integer.parseInt(p[at + 1]) : 0;
            return major > 2 || (major == 2 && minor >= 39);
        } catch (Throwable t) {
            return false;
        }
    }
}
