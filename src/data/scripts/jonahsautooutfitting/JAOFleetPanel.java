package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * "Optimize fleet" (JAOFleetApply). 0.5.57 (user 11/16: the button should open a panel with every setting first): the
 * panel opens on its settings (sources, shops and credit limit, s-mods, officers, augments; per save, JAOFleetOptions).
 * Plan fleet plans the whole fleet a frame at a time, then shows what would change on every ship (weapons, wings,
 * hullmods off and on, s-mods, purchases, s-mod changes), the fleet before and after, and where the items come from.
 * Settings goes back to the settings. Nothing changes until Apply to all ships.
 */
final class JAOFleetPanel extends JAOOverlayPanel {
    static final float W = 900f, H = 600f;
    /** Makes a fresh plan from the settings. */
    final java.util.function.Supplier<JAOFleetApply> starter;
    /** The refit panel (the shops' trade rules), or null. */
    final Object refit;
    JAOFleetApply job;   // null on the settings view, or when planning couldn't start
    /** On the settings view (no plan yet). */
    boolean setup = true;
    /** Opens Fleet analysis (null: no button). */
    final Runnable analysis;
    boolean failed;
    ButtonAPI apply, storageBox, storedBox, legalBox, blackBox, smodsBox, changeBox, officersBox, coresBox, augmentsBox, alterationsBox;
    /** 0.5.114: ESR upgrade levels (JAOUpgrades): the box, materials, overclock and one box per ship type. */
    ButtonAPI upgradesBox, upMaterialsBox, upOverclockBox, upQualityBox, upFillBox;
    /** 0.5.126: ESR augment fabrication (JAOAugments.FABRICATE). */
    ButtonAPI fabBox;
    /** 0.5.122: Starship Legends trait suggestions (JAOTraits). */
    ButtonAPI traitsBox;
    ButtonAPI specialistBox;
    ButtonAPI[] upTypeBoxes;
    static final String[] UP_IDS = {"upF", "upD", "upC", "upK", "upV"};
    static final String[] UP_KEYS = {JAOUpgrades.TYPE_FRIGATES, JAOUpgrades.TYPE_DESTROYERS, JAOUpgrades.TYPE_CRUISERS, JAOUpgrades.TYPE_CAPITALS, JAOUpgrades.TYPE_CIVILIAN};
    /** 0.5.73: s-mods by ship type (frigates, destroyers, cruisers, capitals, civilian). */
    ButtonAPI[] typeBoxes, repairBoxes;
    ButtonAPI repairBox, reverseBox;
    /** 0.5.77: "pick:<member id>" -> its box (ships picked for d-mod repairs). */
    final java.util.Map<String, ButtonAPI> pickBoxes = new java.util.LinkedHashMap<>();
    static final String[] REPAIR_IDS = {"repairF", "repairD", "repairC", "repairK", "repairV"};
    static final String[] REPAIR_KEYS = {JAOFleetOptions.REPAIR_FRIGATES, JAOFleetOptions.REPAIR_DESTROYERS, JAOFleetOptions.REPAIR_CRUISERS,
            JAOFleetOptions.REPAIR_CAPITALS, JAOFleetOptions.REPAIR_CIVILIAN};
    static final String[] TYPE_IDS = {"smodsF", "smodsD", "smodsC", "smodsK", "smodsV"};
    static final String[] TYPE_KEYS = {JAOFleetOptions.SMODS_FRIGATES, JAOFleetOptions.SMODS_DESTROYERS, JAOFleetOptions.SMODS_CRUISERS,
            JAOFleetOptions.SMODS_CAPITALS, JAOFleetOptions.SMODS_CIVILIAN};
    TooltipMakerAPI status;
    /** 0.5.130: what Plan fleet reads first (stored ships, shop restock), a few a frame; null once the plan has started. */
    JAOFleetApply.Prep prep;
    /** 0.5.130: Apply to all ships is running, a few ships a frame (JAOFleetApply.applyStep). */
    boolean applying;
    private float sinceApply;
    /** Milliseconds of a frame the apply and the Plan fleet reads may use. */
    static final long FRAME_MS = 8L;
    /** 0.5.130: the planning time line, kept over the Less and More clicks (they don't change it). */
    private String eta;
    private boolean etaKeep;

    JAOFleetPanel(java.util.function.Supplier<JAOFleetApply> starter, Object refit, Runnable close, Runnable analysis, boolean overlay) {
        super(close, overlay);
        this.starter = starter;
        this.refit = refit;
        this.analysis = analysis;
    }

    static JAOFleetApply start(Object refit) {
        try {
            return new JAOFleetApply(refit);
        } catch (Throwable t) {
            Global.getLogger(JAOFleetPanel.class).error("Auto Outfitting: Optimize fleet couldn't start", t);
            return null;
        }
    }

    @Override String title() { return "Optimize fleet"; }
    @Override float width() { return W; }
    @Override float height() { return H; }
    static JAOFleetApply start(Object refit, JAOFleetApply.Prep prep) {
        try {
            return new JAOFleetApply(refit, prep);
        } catch (Throwable t) {
            Global.getLogger(JAOFleetPanel.class).error("Auto Outfitting: Optimize fleet couldn't start", t);
            return null;
        }
    }

    @Override String progress() { return prep != null ? prep.progress() : job == null ? "" : job.progress(); }

    @Override
    boolean work() {
        if (setup) return true;
        if (prep != null) {
            boolean read = true;
            try {
                read = prep.step(FRAME_MS);
            } catch (Throwable t) {
                Global.getLogger(JAOFleetPanel.class).error("Auto Outfitting: Optimize fleet couldn't read the stored ships and shops in steps", t);
                prep = null;
                job = starter.get();
                return job == null;
            }
            if (!read) return false;
            JAOFleetApply.Prep p = prep;
            prep = null;
            job = start(refit, p);
            return job == null;
        }
        if (job == null) return true;
        try {
            return job.step(25L);
        } catch (Throwable t) {
            Global.getLogger(JAOFleetPanel.class).error("Auto Outfitting: Optimize fleet planning failed", t);
            failed = true;
            return true;
        }
    }

    @Override
    void buildResult() {
        if (setup) buildSetup();
        else buildPlan();
    }

    // ------------------------------------------------------------------ settings

    /**
     * About how long Plan fleet takes with what's here now (0.5.66, JAOPlanTimes): the kinds of weapons and LPCs it can
     * pick from (fleet cargo, what's on the ships, storage here when it's used, the shops when they're ticked), each
     * unlocked warship's choosable slots, s-mod planning where the ship has room and story points are above the reserve,
     * civilian fits and officer placement. Null if it can't be worked out.
     */
    private String planTime(MarketAPI market, List<JAOShops.Shop> shops, boolean hasStorage) {
        try {
            com.fs.starfarer.api.campaign.CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
            java.util.Map<String, Integer> w = new java.util.TreeMap<>(), f = new java.util.TreeMap<>();
            JAOFleetPlan.addCargo(pf.getCargo(), w, f);
            if (hasStorage && JAOFleetOptions.useStorage()) JAOFleetPlan.addCargo(Misc.getStorageCargo(market), w, f);
            List<com.fs.starfarer.api.fleet.FleetMemberAPI> members = pf.getFleetData().getMembersListCopy();
            for (com.fs.starfarer.api.fleet.FleetMemberAPI m : members) if (m.getVariant() != null) JAOFleetPlan.addMountedWithModules(m.getVariant(), w, f);
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (String k : w.keySet()) ids.add("w:" + k);
            for (String k : f.keySet()) ids.add("f:" + k);
            if (shops != null && (JAOFleetOptions.buyLegal() || JAOFleetOptions.buyBlack())) {
                List<com.fs.starfarer.api.plugins.AutofitPlugin.AvailableWeapon> sw = new ArrayList<>();
                List<com.fs.starfarer.api.plugins.AutofitPlugin.AvailableFighter> sf = new ArrayList<>();
                JAOShops.stock(shops, JAOFleetOptions.buyLegal(), JAOFleetOptions.buyBlack(), sw, sf);
                for (com.fs.starfarer.api.plugins.AutofitPlugin.AvailableWeapon a : sw) ids.add("w:" + a.getId());
                for (com.fs.starfarer.api.plugins.AutofitPlugin.AvailableFighter a : sf) ids.add("f:" + a.getId());
            }
            int kinds = ids.size();
            List<com.fs.starfarer.api.fleet.FleetMemberAPI> ships = JAOFleetPlan.combatShips(members, new int[1]);
            float pass = 0f;
            int planned = 0;
            for (com.fs.starfarer.api.fleet.FleetMemberAPI m : ships) {
                if (JAOLocks.locked(m) || JAOOptimizer.noAutofit(m) || m.getVariant() == null) continue;
                planned++;
                pass += JAOPlanTimes.shipWork(m);
            }
            int civilians = JAOSettings.civilianLogistics ? JAOFleetPlan.civilianShips(members).size() : 0;
            int cells = JAOFleetApply.placeOfficers() ? planned * (pf.getFleetData().getOfficersCopy().size() + 1) : 0;
            cells += JAOCores.estimateCells(hasStorage && JAOFleetOptions.useStorage() ? Misc.getStorageCargo(market) : null);
            float total = JAOPlanTimes.estimate(pass * JAOPlanTimes.kindsFactor(kinds), civilians, cells);
            Global.getLogger(JAOFleetPanel.class).info("Auto Outfitting: planning estimate " + Math.round(total) + " s (" + planned + " warships, " + kinds
                    + " kinds of weapons and LPCs, " + civilians + " civilian, " + cells + " officer or core and ship pairs, planner rate " + JAOPlanTimes.rate + ", share " + JAOPlanTimes.duty + ", passes " + JAOPlanTimes.passes + ")");
            return JAOPlanTimes.text(total);
        } catch (Throwable t) {
            Global.getLogger(JAOFleetPanel.class).warn("Auto Outfitting: couldn't estimate the planning time", t);
            return null;
        }
    }

    private void buildSetup() {
        Color h = Misc.getHighlightColor(), g = Misc.getGrayColor();
        MarketAPI market = JAOFleetApply.dockedMarket();
        CampaignUIAPI.CoreUITradeMode guess = market == null ? CampaignUIAPI.CoreUITradeMode.NONE
                : market.getFaction().isHostileTo(Factions.PLAYER) ? CampaignUIAPI.CoreUITradeMode.SNEAK : CampaignUIAPI.CoreUITradeMode.OPEN;
        com.fs.starfarer.api.campaign.CoreUIAPI ui = JAOShops.ui(refit, guess);
        CampaignUIAPI.CoreUITradeMode mode = market == null ? guess : JAOShops.mode(ui);
        List<JAOShops.Shop> shops = market == null ? new ArrayList<>() : JAOShops.at(market, ui, false);
        boolean hasStorage = market != null && Misc.playerHasStorageAccess(market);
        float credits = 0f;
        try { credits = Global.getSector().getPlayerFleet().getCargo().getCredits().get(); } catch (Throwable ignored) { }

        TooltipMakerAPI t = scroller(W - 20f, H - 70f);
        t.addSectionHeading(title(), Alignment.MID, 0f);
        t.addPara("These settings are just for this save. Plan fleet shows you every change before anything happens, and nothing actually changes until you hit Apply to all ships.", 6f, g);
        if (!etaKeep) eta = planTime(market, shops, hasStorage);
        etaKeep = false;
        if (eta != null) t.addPara("With what you've got here right now, planning should take %s. It learns how fast your PC is from every run, so this gets more accurate over time.", 4f, g, h, eta);

        t.addSectionHeading("Weapons and LPCs", Alignment.MID, 10f);
        t.addPara("It always uses whatever's on the ships and in your fleet cargo.", 4f, g);
        storageBox = box(t, "Use storage here", "storage", JAOFleetOptions.useStorage());
        t.addPara(esc(hasStorage ? "This is your storage at " + market.getName() + ", and anything that comes off and doesn't get used goes there."
                : "You don't have storage here."), 0f, g);
        storedBox = box(t, "Strip stored ships", "stored", JAOFleetApply.stripStored());
        t.addPara("Weapons and LPCs on the ships you've got stored here get added to the stock (locked ships keep theirs). This needs Use storage here on.", 0f, g);
        String legal = JAOShops.names(shops, false), black = JAOShops.names(shops, true);
        legalBox = box(t, "Buy from legal shops", "legal", JAOFleetOptions.buyLegal());
        t.addPara(esc(legal.isEmpty() ? "None of the legal shops here will sell to you." : "Here: " + legal + "."), 0f, g);
        blackBox = box(t, "Buy from black markets", "black", JAOFleetOptions.buyBlack());
        t.addPara(esc(black.isEmpty() ? "There's no black market here." : "Here: " + black + "."), 0f, g);
        float share = JAOFleetOptions.budget();
        t.addPara("Credit limit: %s of your credits (%s). This covers both shop items and s-mod changes.", 6f, h,
                Math.round(share * 100f) + "%", Misc.getDGSCredits((float) Math.floor(credits * share)));
        // 0.5.63: Less and More sit in their own small panel. Placed side by side in the text element, everything after
        // them followed More's x and was cut off at the right edge.
        com.fs.starfarer.api.ui.CustomPanelAPI row = Global.getSettings().createCustom(166f, 22f, new com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin() {
            @Override public void buttonPressed(Object id) { JAOFleetPanel.this.buttonPressed(id); }
        });
        TooltipMakerAPI rb = row.createUIElement(166f, 22f, false);
        ButtonAPI less = rb.addButton("Less", "budgetDown", 80f, 22f, 0f);
        ButtonAPI more = rb.addButton("More", "budgetUp", 80f, 22f, 0f);
        less.getPosition().inTL(0f, 0f);
        more.getPosition().rightOfTop(less, 6f);
        row.addUIElement(rb).inTL(0f, 0f);
        t.addCustom(row, 4f);
        less.setEnabled(share > JAOFleetOptions.BUDGETS[0] + 0.001f);
        more.setEnabled(share < JAOFleetOptions.BUDGETS[JAOFleetOptions.BUDGETS.length - 1] - 0.001f);
        t.addPara("Anything it buys has to add %s score per 10,000 credits it costs (that's Minimum gain to buy in the settings). Owned-only weapons never get bought.", 4f, g, h,
                JAOSMods.pct(JAOSettings.buyGain));

        t.addSectionHeading("S-mods", Alignment.MID, 10f);
        int sp = 0;
        try { sp = Global.getSector().getPlayerStats().getStoryPoints(); } catch (Throwable ignored) { }
        smodsBox = box(t, "Build in s-mods with story points", "smods", JAOFleetOptions.smods());
        t.addPara(esc("You've got " + sp + " story points and it always keeps " + JAOSettings.smodReserve + " of them (Story points to keep in the settings). Frigates get at most "
                + JAOSettings.smodMaxFrigate + " s-mods and destroyers " + JAOSettings.smodMaxDestroyer + (JAOSettings.smodBySize ? ", and smaller ships need a bigger gain before they get one" : "") + "."), 0f, g);
        // 0.5.73 (user 11/19: "Add a toggle in here", "For each type"): which ship types get s-mods, one box each in a row
        // of their own (like Less and More, so the text after them isn't pushed right)
        t.addPara("These ship types get s-mods:", 4f, g);
        boolean[] on = {JAOFleetOptions.smodsOn(com.fs.starfarer.api.combat.ShipAPI.HullSize.FRIGATE), JAOFleetOptions.smodsOn(com.fs.starfarer.api.combat.ShipAPI.HullSize.DESTROYER),
                JAOFleetOptions.smodsOn(com.fs.starfarer.api.combat.ShipAPI.HullSize.CRUISER), JAOFleetOptions.smodsOn(com.fs.starfarer.api.combat.ShipAPI.HullSize.CAPITAL_SHIP),
                JAOFleetOptions.smodsCivilian()};
        typeBoxes = typeRow(t, TYPE_IDS, on);
        t.addPara("This goes for Optimal on the refit screen too. Civilian means the fleet-wide hullmods on the civilian ships you're keeping.", 2f, g);
        boolean here = JAOFleetOptions.changeSmodsHere(market, mode);
        changeBox = box(t, "Change s-mods with credits", "change", JAOFleetOptions.changeSmods());
        t.addPara(esc(here ? "This uses the game's own Change s-mods at your colony, which runs " + Misc.getDGSCredits(JAOFleetOptions.changePrice(com.fs.starfarer.api.combat.ShipAPI.HullSize.FRIGATE))
                + " to " + Misc.getDGSCredits(JAOFleetOptions.changePrice(com.fs.starfarer.api.combat.ShipAPI.HullSize.CAPITAL_SHIP))
                + " per s-mod removed or added depending on hull size. A change has to make the ship at least " + JAOSMods.pct(JAOSettings.smodChangeMinGain) + " stronger (more on small ships), so it gets used pretty sparingly."
                : "This only works at your own colony with heavy industry."), 0f, g);

        // 0.5.75 (user 11/20): d-mod repairs, after everything else, with their own box and one per ship type
        t.addSectionHeading("D-mods", Alignment.MID, 10f);
        repairBox = box(t, "Remove d-mods", "repair", JAOFleetOptions.repair());
        t.addPara("Once the weapons, hullmods and s-mods are all planned, the Domain-grade Parts in your cargo and storage here and whatever's left of the credit limit go to d-mods. "
                + "Parts take them off one at a time, starting with whichever d-mod hurts its ship the most (bigger ships count for more, and your flagship double). "
                + "A restoration for credits clears a whole ship at once, so it only gets picked when that's the better deal, and it needs a spaceport.", 0f, g);
        com.fs.starfarer.api.combat.ShipAPI.HullSize[] sizes = {com.fs.starfarer.api.combat.ShipAPI.HullSize.FRIGATE, com.fs.starfarer.api.combat.ShipAPI.HullSize.DESTROYER,
                com.fs.starfarer.api.combat.ShipAPI.HullSize.CRUISER, com.fs.starfarer.api.combat.ShipAPI.HullSize.CAPITAL_SHIP};
        boolean[] ron = new boolean[5];
        for (int i = 0; i < 4; i++) ron[i] = JAOFleetOptions.repairType(sizes[i], false);
        ron[4] = JAOFleetOptions.repairType(null, true);
        repairBoxes = typeRow(t, REPAIR_IDS, ron);
        // 0.5.77 (user 11/20: "I only want this ship and that ship"): pick ships; with any picked, only those get repaired
        pickBoxes.clear();
        List<com.fs.starfarer.api.fleet.FleetMemberAPI> dmodShips = new ArrayList<>();
        try {
            for (com.fs.starfarer.api.fleet.FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
                if (m.getVariant() != null && !JAOOptimizer.removableDmods(m.getVariant()).isEmpty()) dmodShips.add(m);
            }
        } catch (Throwable ignored) { }
        // 0.5.82: ticks of ships that have no d-mods left (or left the fleet) are dropped, so none ticked means the types above
        java.util.List<String> dmodIds = new ArrayList<>();
        for (com.fs.starfarer.api.fleet.FleetMemberAPI m : dmodShips) dmodIds.add(m.getId());
        JAOFleetOptions.keepRepairPicks(dmodIds);
        if (!dmodShips.isEmpty()) {
            t.addPara("Or pick the ships yourself. Ticking a ship turns repairs on, and then only the ticked ships get repaired (the types above don't matter, and the ship you're looking at counts too). With none ticked, Remove d-mods does every ship of the ticked types:", 4f, g);
            java.util.Set<String> picks = JAOFleetOptions.repairPicks();
            for (com.fs.starfarer.api.fleet.FleetMemberAPI m : dmodShips) {
                int n = JAOOptimizer.removableDmods(m.getVariant()).size();
                String name = (m.getShipName() == null || m.getShipName().isEmpty() ? m.getHullSpec().getHullName() : m.getShipName())
                        + " (" + m.getHullSpec().getHullName() + ", " + n + " d-mod" + (n > 1 ? "s" : "") + (m.isFlagship() ? ", flagship" : "") + ")";
                pickBoxes.put("pick:" + m.getId(), box(t, name, "pick:" + m.getId(), picks.contains(m.getId())));
            }
        }

        t.addSectionHeading("Officers, AI cores and augments", Alignment.MID, 10f);
        officersBox = box(t, "Place officers", "officers", JAOFleetApply.placeOfficers());
        t.addPara("Officers move to wherever they help the fleet the most, and bigger ships count for more. You stay on your own ship.", 0f, g);
        coresBox = null;
        if (JAOCores.shown()) {
            coresBox = box(t, "Place AI cores", "cores", JAOCores.place());
            t.addPara(esc("AI cores go to whichever automated ships they help the most, from your cargo, the storage here and the ships that have one now. Cores from other mods count too. "
                    + JAOCores.limitText() + " Cores you've fully integrated stay where they are."), 0f, g);
        }
        augmentsBox = null;
        fabBox = null;
        if (JAOEsr.present()) {
            augmentsBox = box(t, "Place augments", "augments", JAOAugments.place());
            t.addPara("Extra Systems augments go to whichever ship they help the most. This only works at a friendly market with a spaceport.", 0f, g);
            if (JAOEsr.fabrication()) {
                fabBox = box(t, "Fabricate augments", "fabAugments", JAOAugments.fabricate());
                t.addPara(esc("At a market with Orbital Works, a free augment slot gets a new augment made for it when that adds " + JAOSMods.pct(JAOSettings.esrMinGain)
                        + " to the ship's build score per 10,000 credits, the same bar an upgrade level has. They cost ESR's price in credits and come out of the credit limit before anything else."), 0f, g);
            }
        }
        alterationsBox = null;
        if (JAOAlterations.present()) {
            alterationsBox = box(t, "Place alterations", "alterations", JAOAlterations.place());
            t.addPara("Hull alterations go to whichever ship they help the most, from your cargo, the storage here and the ships that have one now. "
                    + "Efficient Procedures goes to the ships that cost the most to run. AI Conversion, the crew conversions, Primordial Stream and Delta Assistant are left to you.", 0f, g);
        }
        // 0.5.114 (user 12/09): Extra System Reloaded upgrade levels, bought at the bay from what the credit limit has left
        upgradesBox = null;
        upMaterialsBox = null;
        upOverclockBox = null;
        upQualityBox = null;
        upFillBox = null;
        upTypeBoxes = null;
        if (JAOEsr.present() && JAOEsr.upgrades()) {
            t.addSectionHeading("Extra Systems upgrades", Alignment.MID, 10f);
            upgradesBox = box(t, "Buy upgrade levels", "upgrades", JAOUpgrades.buy());
            int cap = JAOUpgrades.cap(null, JAOUpgrades.overclock());
            boolean ownCaps = JAOSettings.esrMaxLevel > 0 || JAOSettings.esrMaxFrigate + JAOSettings.esrMaxDestroyer + JAOSettings.esrMaxCruiser + JAOSettings.esrMaxCapital > 0;
            t.addPara(esc("Once everything else is planned, whatever's left of the credit limit buys Extra Systems upgrade levels at ESR's prices here. "
                    + "The order is " + JAOUpgrades.orderName(JAOSettings.esrOrder) + ". "
                    + (JAOSettings.esrPick.length > 0 ? "You've listed the upgrades to buy in the settings, so warships only get those, first one first. "
                    : "On a warship the level that adds the most to its build score per credit goes first, and it has to add " + JAOSMods.pct(JAOSettings.esrMinGain)
                    + " per 10,000 credits (Minimum gain per upgrade level in the settings). The upgrade weights in the settings lean each hull toward its role, like Hangars on a carrier. ")
                    + (ownCaps ? "Levels stop at your caps in the settings. " : "Levels stop at " + cap + " (ESR's maximum). ")
                    + "This only works at a friendly market with a spaceport."), 0f, g);
            t.addPara(esc("These ship types get levels (civilian ships get " + (JAOSettings.esrCivilianPick.length > 0 ? String.join(", ", JAOSettings.esrCivilianPick) + ", a level at a time on whichever is lowest"
                    : "nothing, since Upgrades for civilian ships is empty in the settings") + "):"), 4f, g);
            boolean[] uon = {JAOUpgrades.typeOn(com.fs.starfarer.api.combat.ShipAPI.HullSize.FRIGATE, false), JAOUpgrades.typeOn(com.fs.starfarer.api.combat.ShipAPI.HullSize.DESTROYER, false),
                    JAOUpgrades.typeOn(com.fs.starfarer.api.combat.ShipAPI.HullSize.CRUISER, false), JAOUpgrades.typeOn(com.fs.starfarer.api.combat.ShipAPI.HullSize.CAPITAL_SHIP, false),
                    JAOUpgrades.typeOn(null, true)};
            upTypeBoxes = typeRow(t, UP_IDS, uon);
            upMaterialsBox = box(t, "Pay with materials first", "upMaterials", JAOUpgrades.materials());
            t.addPara(esc("ESR's materials price takes no credits, just goods worth 60 percent of the credit price: metals, heavy machinery, rare metals, volatiles, supplies and the like, from your cargo first and then storage here. "
                    + "A level gets paid that way while the goods are there, and in credits once they aren't. Your fleet keeps " + Math.round(JAOUpgrades.SUPPLY_DAYS) + " days of supplies in cargo."), 0f, g);
            upQualityBox = box(t, "Improve hull quality", "upQuality", JAOUpgrades.qualityOn());
            t.addPara(esc("Hull quality multiplies every upgrade level on a ship. A quality step gets bought when it adds more per credit than the ship's next level"
                    + (JAOSettings.esrQualityMax > 0 ? ", up to " + JAOSettings.esrQualityMax + " percent (Highest hull quality to buy in the settings)" : "")
                    + ". ESR only sells it at a market with Heavy Industry or Orbital Works."), 0f, g);
            upFillBox = box(t, "Max out the rest", "upFill", JAOUpgrades.fill());
            t.addPara(esc("Once no level is worth its price any more, whatever's still left of the credit limit buys the rest of the levels, cheapest first. "
                    + "Warships get their combat levels and hull quality first. Then every ship gets logistics, cargo holds and sensors, and warships get conditioning too. Combat levels on civilian ships come last. No story points go into this."), 0f, g);
            upOverclockBox = box(t, "Overclock with story points", "upOverclock", JAOUpgrades.overclock());
            t.addPara(esc("Levels past ESR's maximum (" + JAOEsr.maxLevel() + ") cost a story point each on top of the price, from what the s-mods leave above the "
                    + JAOSettings.smodReserve + " kept."), 0f, g);
        }
        // 0.5.122 (user 12/09): Starship Legends trait suggestions
        traitsBox = null;
        if (JAOLegends.present()) {
            t.addSectionHeading("Starship Legends", Alignment.MID, 10f);
            traitsBox = box(t, "Answer trait suggestions", "traits", JAOTraits.answer());
            t.addPara(esc("When a ship has a trait suggestion open, the plan takes whichever of the two traits is worth more to that ship. "
                    + "On a warship that's whichever one does more for its build score, and on a civilian ship the logistics traits count for more. "
                    + "If the trait it already has is the better one, the suggestion gets disregarded. Locked ships keep their suggestions. "
                    + "Trait weights in the settings lets you make a trait count for more or less."), 0f, g);
        }
        // 0.5.138 (user 12/16): specialists from Jaydee Proficiencies, when one on a ship has a skill point open
        specialistBox = null;
        if (JAOSpecialists.present()) {
            t.addSectionHeading("Specialists", Alignment.MID, 10f);
            specialistBox = box(t, "Pick specialist skills", "specialists", JAOSpecialists.pick());
            t.addPara(esc("When a specialist has a skill point open, the plan picks the skill that does the most for the build score of the ship they're on. "
                    + "Skills that take an item, like an Omega Core, only get suggested. Picks can still be swapped in the Specialists tab."), 0f, g);
        }
        // 0.5.81 (user 11/23): Reverse Engineered Private Arsenal
        reverseBox = null;
        if (JAOReverse.present()) {
            t.addSectionHeading("Reverse engineering", Alignment.MID, 10f);
            reverseBox = box(t, "Send new items to reverse engineering", "reverse", JAOFleetOptions.reverse());
            int tier = JAOReverse.tier(market);
            t.addPara(esc("At a colony with a Reverse Engineering Hub, one of every weapon the hub hasn't done yet goes into its Reverse Engineering Storage, and fighter wings too from Hub II. "
                    + "Spares in cargo and storage go first. If a ship has the only one, it comes off that ship. "
                    + "When the hub's done, the Private Arsenal sells them, and Buy from legal shops uses it. A free arsenal (Omega core) gets used either way. "
                    + (JAOReverse.storage(market) != null ? "Here: Reverse Engineering Hub " + (tier == 3 ? "III" : tier == 2 ? "II" : "I") + "." : "There's no Reverse Engineering Hub of yours here.")), 0f, g);
        }
        place(t, 10f, 10f);

        TooltipMakerAPI buttons = element(W - 20f, 40f, false, 10f, H - 50f);
        ButtonAPI plan = buttons.addButton("Plan fleet", "plan", 220f, 30f, 0f);
        ButtonAPI c = buttons.addButton("Close", "close", 140f, 30f, 0f);
        c.getPosition().rightOfTop(plan, 10f);
        if (analysis != null) {
            ButtonAPI a = buttons.addButton("Fleet analysis", "analysis", 160f, 30f, 0f);
            a.getPosition().rightOfTop(c, 10f);
        }
    }

    /** 0.5.73 / 0.5.75: one box per ship type in a row of their own (like Less and More, so the text after them isn't pushed right). */
    private ButtonAPI[] typeRow(TooltipMakerAPI t, String[] ids, boolean[] on) {
        String[] names = {"Frigates", "Destroyers", "Cruisers", "Capitals", "Civilian"};
        float bw = 112f, rowW = bw * names.length;
        com.fs.starfarer.api.ui.CustomPanelAPI types = Global.getSettings().createCustom(rowW, 22f, new com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin() {
            @Override public void buttonPressed(Object id) { JAOFleetPanel.this.buttonPressed(id); }
        });
        TooltipMakerAPI tb = types.createUIElement(rowW, 22f, false);
        ButtonAPI[] out = new ButtonAPI[names.length];
        for (int i = 0; i < names.length; i++) {
            out[i] = tb.addCheckbox(bw - 6f, 22f, names[i], ids[i], ButtonAPI.UICheckboxSize.SMALL, 0f);
            out[i].setChecked(on[i]);
            if (i == 0) out[i].getPosition().inTL(0f, 0f);
            else out[i].getPosition().rightOfTop(out[i - 1], 6f);
        }
        types.addUIElement(tb).inTL(0f, 0f);
        t.addCustom(types, 2f);
        return out;
    }

    private static ButtonAPI box(TooltipMakerAPI t, String label, String id, boolean on) {
        ButtonAPI b = t.addCheckbox(420f, 22f, label, id, ButtonAPI.UICheckboxSize.SMALL, 4f);
        b.setChecked(on);
        return b;
    }

    // ------------------------------------------------------------------ the plan

    private void buildPlan() {
        Color h = Misc.getHighlightColor(), g = Misc.getGrayColor(), bad = Misc.getNegativeHighlightColor();
        TooltipMakerAPI head = element(W - 20f, 60f, false, 10f, 10f);
        head.addSectionHeading(title(), Alignment.MID, 0f);
        if (job == null || failed) {
            head.addPara("Couldn't plan the fleet (see starsector.log).", 6f, bad);
            planButtons(false);
            return;
        }
        int planned = 0;
        for (JAOFleetPlan.ShipPlan s : job.fleet.ships) if (s.plan != null) planned++;
        head.addPara("Planned every combat ship together: %s ships, and %s of them change.", 6f, h, "" + planned, "" + job.changedShips);

        TooltipMakerAPI list = scroller(W - 20f, H - 170f);
        Color text = Global.getSettings().getColor("standardTextColor");
        list.addPara("Summary", 0f, h);
        list.addPara(esc(JAOOrderPanel.mixLine(job.before, job.fleet.mix())), 2f, g);
        String from = job.storage != null ? "fleet cargo and your storage at " + job.market.getName() + " (" + job.fromStorage + " items from storage)"
                : "fleet cargo" + (job.storageOff ? " (Use storage here is off)" : job.market == null ? "" : " (you don't have storage here)");
        list.addPara("Weapons and LPCs: what the ships carry, plus " + esc(from) + ". Anything that comes off and doesn't get used again goes to "
                + (job.storage != null ? "that storage." : "cargo."), 2f, g);
        if (job.buyLegal || job.buyBlack) {
            if (job.buyItems > 0) list.addPara("Shops: %s weapons and LPCs for %s.", 2f, h, "" + job.buyItems, Misc.getDGSCredits((float) job.buyTotal));
            else list.addPara(job.shops.isEmpty() ? "Shops: none here will sell to you." : "Shops: nothing worth its price.", 2f, g);
        }
        if (job.creditLimit > 0f) list.addPara("Credit limit: %s, and the plan spends %s.", 2f, h,
                Misc.getDGSCredits(job.creditLimit), Misc.getDGSCredits((float) (job.buyTotal + job.changeTotal + job.fabSpent() + (job.upgrades == null ? 0 : job.upgrades.spent))));
        int sp = Global.getSector().getPlayerStats().getStoryPoints();
        if (!job.smods) list.addPara("S-mods: none built (Build in s-mods is off).", 2f, g);
        else if (job.storyPoints > 0) list.addPara("S-mods: %s to build in, one story point each (you have %s, keeping %s" + (JAOSettings.smodFleetMax > 0 ? ", at most " + JAOSettings.smodFleetMax + " per Optimize fleet" : "") + ").", 2f, h,
                "" + job.storyPoints, "" + sp, "" + JAOSettings.smodReserve);
        else list.addPara("S-mods: none to build (ships full, no story points above the %s kept" + (JAOSettings.smodFleetMax > 0 ? ", Story points per Optimize fleet at " + JAOSettings.smodFleetMax : "") + ", or nothing worth one).", 2f, g, h, "" + JAOSettings.smodReserve);
        if (job.changeOn) {
            if (!job.changeHere) list.addPara("S-mod changes: only at your own colony with heavy industry.", 2f, g);
            else if (job.smodChanges > 0) list.addPara("S-mod changes: %s for %s.", 2f, h, "" + job.smodChanges, Misc.getDGSCredits((float) job.changeTotal));
            else list.addPara("S-mod changes: none worth the price.", 2f, g);
        }
        StringBuilder notes = new StringBuilder();
        int dmodShips = 0;
        for (JAOFleetPlan.ShipPlan s : job.fleet.ships) if (!s.civilian && dmods(s.member) > 0) dmodShips++;
        if (dmodShips > 0) notes.append(dmodShips).append(dmodShips == 1 ? " ship has" : " ships have")
                .append(" d-mods, so each one gets fitted around its own armor, flux, speed, max CR, flight deck and turrets. ");
        if (job.civilian > 0) notes.append(job.civilian).append(" civilian ships get the logistics fit (campaign hullmods, no weapons, vents and capacitors only with OP left over")
                .append(job.smods && JAOFleetOptions.smodsCivilian() ? "; cruisers, capitals and salvage rigs build in fleet-wide ones). " : "). ");
        if (job.fleet.locked > 0) notes.append(job.fleet.locked).append(job.fleet.locked == 1
                ? " locked ship stays as it is, and what it carries doesn't get used on other ships"
                : " locked ships stay as they are, and what they carry doesn't get used on other ships").append(" (you can lock or unlock on the refit screen). ");
        if (job.fleet.failed > 0) {
            // 0.5.60: a ship that failed on a later pass keeps the plan of an earlier one
            int stay = 0, earlier = 0;
            for (JAOFleetPlan.ShipPlan s : job.fleet.ships) if (s.failed) { if (s.plan == null) stay++; else earlier++; }
            if (stay > 0) notes.append(stay).append(stay == 1 ? " ship couldn't be planned and stays as it is" : " ships couldn't be planned and stay as they are").append(" (see starsector.log). ");
            if (earlier > 0) notes.append(earlier).append(earlier == 1 ? " ship keeps" : " ships keep").append(" the plan of an earlier pass (see starsector.log). ");
        }
        for (JAOFleetPlan.ShipPlan s : job.fleet.ships) {
            if (!s.keep) continue;
            // 0.5.97: the no_autofit tag; 0.5.136: only hulls JAOOptimizer.keepHull names
            if (s.hired) notes.append(s.name).append(" stays as it is, since it's a hired ship and whatever is on it goes with it when the contract ends. ");
            else if (s.noAutofit) notes.append(s.name).append(" stays as it is, since it has nothing a fit can change or its mod runs the fit by script. ");
            else notes.append(s.name).append(" stays as it is, since it's the ship on the refit screen and it still has its stock loadout (show another ship first, or change something on it by hand once). ");
        }
        if (job.crShips > 0) notes.append("Refitting in space costs CR, same as on the refit screen, so ").append(job.crShips)
                .append(job.crShips == 1 ? " ship loses " : " ships lose ").append("up to ").append(Math.round(job.crMax * 100f))
                .append("% (shown per ship). Refits at a market don't cost CR. ");
        if (notes.length() > 0) list.addPara(esc(notes.toString().trim()), 2f, g);
        if (job.repairOn) {
            if (job.repairs.isEmpty()) list.addPara("D-mods: nothing gets repaired this time (no parts or credits left for it, or no ticked ship type has d-mods).", 2f, g);
            else {
                list.addPara(esc("D-mods: " + (job.repairParts > 0 ? job.repairParts + " Domain-grade Parts" : "") + (job.repairParts > 0 && job.repairCredits > 0 ? " and " : "")
                        + (job.repairCredits > 0 ? Misc.getDGSCredits(job.repairCredits) : "") + " go to these:"), 2f, h);
                for (JAODmods.Repair r : job.repairs) list.addPara(esc("    " + r.ship.name + ": " + r.describe()), 0f, g);
            }
        }
        if (job.reverseHere != null) {
            int n = job.reverseW.size() + job.reverseF.size();
            if (n > 0) list.addPara(esc("Reverse engineering: " + n + (n == 1 ? " item goes" : " items go") + " into the Reverse Engineering Storage: "
                    + JAOReverse.names(job.reverseW, job.reverseF, 12) + "."), 2f, h);
            else list.addPara("Reverse engineering: the hub has done or is doing everything you've got.", 2f, g);
        }
        if (job.officers != null) {
            int moves = job.officerMoves();
            if (moves > 0) list.addPara("Officers: %s move to wherever they help the fleet the most. You stay on your own ship.", 2f, h, "" + moves);
            else list.addPara("Officers: every officer's already where they help the fleet the most.", 2f, g);
        }
        if (job.cores != null) {
            int moves = job.coreMoves();
            if (moves > 0) list.addPara("AI cores: %s ships change their core, and each one goes to whichever automated ship it helps the most.", 2f, h, "" + moves);
            else list.addPara("AI cores: every core's already where it helps the fleet the most.", 2f, g);
            list.addPara(esc(job.cores.pointsText()), 2f, g);
            if (!job.cores.unused.isEmpty()) list.addPara(esc("AI cores not placed: " + String.join(", ", job.cores.unused) + "."), 2f, g);
        }
        if (job.alterations != null && job.alterations.any()) {
            int moves = job.alterationMoves();
            if (moves > 0) list.addPara("Alterations: %s ships change their hull alteration, and each one goes to whichever ship it helps the most.", 2f, h, "" + moves);
            else list.addPara("Alterations: every hull alteration's already on the ship it helps the most.", 2f, g);
            if (!job.alterations.unused.isEmpty()) list.addPara(esc("Alterations not placed: " + String.join(", ", job.alterations.unused) + "."), 2f, g);
        }
        if (job.augments != null && job.augments.any()) {
            int moves = job.augmentMoves();
            if (moves > 0) list.addPara("Augments: %s ships change augments, and each one goes to whichever ship it helps the most.", 2f, h, "" + moves);
            else list.addPara("Augments: every augment's already on the ship it helps the most.", 2f, g);
            if (!job.augments.unused.isEmpty()) list.addPara(esc("Augments not placed: " + String.join(", ", job.augments.unused) + ". They'll stay in cargo or storage."), 2f, g);
            if (job.augments.fabCount() > 0) list.addPara(esc("Augments made here: " + job.augments.fabText() + " for " + Misc.getDGSCredits((float) job.augments.fabSpent) + "."), 2f, h);
        } else if (job.augmentsAway) {
            list.addPara("Augments: they only move at a friendly market with a spaceport (Extra Systems bay).", 2f, g);
        }
        if (job.upgrades != null) {
            int n = job.upgradeLevels(), steps = job.upgrades.qualitySteps;
            if (n > 0) {
                String goods = job.upgrades.goodsText();
                list.addPara(esc("Upgrade levels: " + job.upgrades.levels() + (steps > 0 ? " and " + steps + " hull quality step" + (steps == 1 ? "" : "s") : "") + " for " + Misc.getDGSCredits((float) job.upgrades.spent) + (goods.isEmpty() ? "" : " and " + goods)
                        + (job.upgrades.spPlanned > 0 ? " and " + job.upgrades.spPlanned + " story point" + (job.upgrades.spPlanned > 1 ? "s" : "") : "") + "."), 2f, h);
            } else list.addPara(esc("Upgrade levels: none this time (" + (job.upgrades.note == null ? "nothing to buy" : job.upgrades.note) + ")."), 2f, g);
        } else if (job.upgradesAway) {
            list.addPara("Upgrade levels: they're only bought at a friendly market with a spaceport (Extra Systems bay).", 2f, g);
        }
        if (job.traits != null && job.traitAnswers() > 0) {
            int n = job.traitAnswers(), tk = job.traits.takes;
            if (tk > 0) list.addPara("Trait suggestions: %s answered, and %s of them swap a trait.", 2f, h, "" + n, "" + tk);
            else list.addPara(esc("Trait suggestions: " + n + " answered, and every ship keeps the trait it has."), 2f, g);
        }
        if (job.specialistSkills() > 0) list.addPara("Specialist skills: %s picked.", 2f, h, "" + job.specialistSkills());
        if (!job.stored.isEmpty()) {
            list.addPara("Stored ships: %s ships in storage here give up %s weapons and LPCs, and whatever the fleet doesn't use goes to storage.", 2f, h, "" + job.stored.size(), "" + job.storedItems);
        } else if (job.storedAway) {
            list.addPara("Stored ships: they only get stripped at a market where you have storage.", 2f, g);
        }

        if (job.officers != null && !job.officers.moves.isEmpty()) {
            list.addPara("Officers", 8f, h);
            for (String m : job.officers.moves) list.addPara("    " + esc(m), 0f, text);
        }
        if (job.cores != null && !job.cores.moves.isEmpty()) {
            list.addPara("AI cores", 8f, h);
            for (String m : job.cores.moves) list.addPara("    " + esc(m), 0f, text);
        }
        if (job.alterations != null && !job.alterations.moves.isEmpty()) {
            list.addPara("Alterations", 8f, h);
            for (String m : job.alterations.moves) list.addPara("    " + esc(m), 0f, text);
        }
        if (job.augments != null && !job.augments.moves.isEmpty()) {
            list.addPara("Augments", 8f, h);
            for (String m : job.augments.moves) list.addPara("    " + esc(m), 0f, text);
        }
        if (job.upgrades != null && !job.upgrades.lines.isEmpty()) {
            list.addPara("Upgrade levels", 8f, h);
            for (String m : job.upgrades.lines) list.addPara("    " + esc(m), 0f, text);
        }
        if (job.traits != null && !job.traits.lines.isEmpty()) {
            list.addPara("Trait suggestions", 8f, h);
            for (String m : job.traits.lines) list.addPara("    " + esc(m), 0f, text);
        }
        if (job.specialists != null && !job.specialists.lines.isEmpty()) {
            list.addPara("Specialist skills", 8f, h);
            for (String m : job.specialists.lines) list.addPara("    " + esc(m), 0f, text);
        }
        list.addPara("Ships", 8f, h);
        int same = 0;
        for (JAOFleetApply.Change c : job.changes) {
            if (!c.any()) { if (!c.ship.locked) same++; continue; }
            List<String> parts = new ArrayList<>();
            if (c.weapons > 0) parts.add(c.weapons + " weapon" + (c.weapons > 1 ? "s" : ""));
            if (c.wings > 0) parts.add(c.wings + " wing" + (c.wings > 1 ? "s" : ""));
            if (c.bought > 0) parts.add(c.bought + " bought");
            for (String m : c.added) parts.add("+" + m);
            for (String m : c.removed) parts.add("-" + m);
            if (!c.smods.isEmpty()) parts.add("s-mod " + String.join(", ", c.smods));
            if (!c.smodsRemoved.isEmpty()) parts.add("s-mod off " + String.join(", ", c.smodsRemoved));
            if (!c.smodsBought.isEmpty()) parts.add("s-mod on " + String.join(", ", c.smodsBought) + " (credits)");
            if (parts.isEmpty() && c.flux > 0) parts.add("vents/capacitors");
            if (c.cr >= 0.005f) parts.add("CR -" + Math.round(c.cr * 100f) + "%");
            // highlight arguments go in as they are (String.format doesn't read them): "CR -12%" needs no escaping
            list.addPara("%s  %s", 3f, new Color[]{h, text}, c.ship.name, String.join(", ", parts));
            String skills = c.ship.civilian ? null : JAOSpecialists.line(job.fleet.captainOf(c.ship.member));
            if (skills != null) list.addPara("    " + esc(skills) + ".", 0f, g);
            for (String n : c.ship.changeNotes) list.addPara("    " + esc(n) + ".", 0f, g);
            for (String n : c.ship.notes) list.addPara("    " + esc(n) + ".", 0f, g);
        }
        if (same > 0) list.addPara(same + " ships already match the plan.", 6f, g);
        // notes on ships the plan doesn't change (a Guru with no plague LPCs to fly)
        for (JAOFleetApply.Change c : job.changes) {
            if (c.any()) continue;
            if (c.ship.locked) list.addPara("%s  %s", 3f, new Color[]{h, g}, c.ship.name, "locked: left as it is.");
            for (String n : c.ship.notes) list.addPara("%s  %s", 3f, new Color[]{h, g}, c.ship.name, n + ".");
        }
        place(list, 10f, 75f);
        // 0.5.102: d-mod repairs and reverse engineering sends count too (a plan with only those couldn't be applied)
        planButtons(job.changedShips > 0 || job.officerMoves() > 0 || job.coreMoves() > 0 || job.alterationMoves() > 0 || job.augmentMoves() > 0 || job.upgradeLevels() > 0 || job.traitAnswers() > 0 || job.specialistSkills() > 0 || !job.stored.isEmpty()
                || !job.repairs.isEmpty() || !job.reverseW.isEmpty() || !job.reverseF.isEmpty());
    }

    private void planButtons(boolean canApply) {
        TooltipMakerAPI buttons = element(W - 20f, 40f, false, 10f, H - 50f);
        apply = buttons.addButton("Apply to all ships", "apply", 220f, 30f, 0f);
        apply.setEnabled(canApply && job != null && !failed);
        ButtonAPI s = buttons.addButton("Settings", "settings", 140f, 30f, 0f);
        s.getPosition().rightOfTop(apply, 10f);
        ButtonAPI c = buttons.addButton("Close", "close", 140f, 30f, 0f);
        c.getPosition().rightOfTop(s, 10f);
        if (analysis != null) {
            ButtonAPI a = buttons.addButton("Fleet analysis", "analysis", 160f, 30f, 0f);
            a.getPosition().rightOfTop(c, 10f);
        }
    }

    /** D-mods on the ship (hullmods tagged dmod). */
    static int dmods(com.fs.starfarer.api.fleet.FleetMemberAPI m) {
        int n = 0;
        try {
            for (String id : m.getVariant().getHullMods()) {
                com.fs.starfarer.api.loading.HullModSpecAPI spec = Global.getSettings().getHullModSpec(id);
                if (spec != null && spec.hasTag("dmod")) n++;
            }
        } catch (Throwable ignored) { }
        return n;
    }

    @Override void closing() { cancelJob(); }

    /** 0.5.130: an apply that is under way is finished in this call (the panel is closing: nothing is left half done). */
    private void finishApply() {
        if (!applying) return;
        applying = false;
        if (job == null) return;
        try {
            job.apply();
        } catch (Throwable t) {
            Global.getLogger(JAOFleetPanel.class).error("Auto Outfitting: Optimize fleet failed while applying", t);
        }
    }

    private void status(String text, Color color) {
        remove(status);
        status = element(W - 20f, 34f, false, 10f, H - 90f);
        status.addPara(esc(text), 0f, color);
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (!applying) return;
        if (job == null) { applying = false; return; }
        boolean done;
        try {
            done = job.applyStep(FRAME_MS);
        } catch (Throwable t) {
            Global.getLogger(JAOFleetPanel.class).error("Auto Outfitting: Optimize fleet failed while applying", t);
            applying = false;
            status("Something went wrong part way (see starsector.log).", Misc.getNegativeHighlightColor());
            return;
        }
        if (done) {
            applying = false;
            status(job.applyMsg + ".", Misc.getPositiveHighlightColor());
            return;
        }
        sinceApply += amount;
        if (sinceApply >= 0.2f) {
            sinceApply = 0f;
            status(job.applyProgress() + " ...", Misc.getHighlightColor());
        }
    }

    private void cancelJob() {
        finishApply();
        prep = null;
        if (job != null) {
            try { job.fleet.cancel(); } catch (Throwable ignored) { }
        }
        job = null;
    }

    private void rebuild() {
        status = null;
        apply = null;
        restart();
    }

    @Override
    public void buttonPressed(Object id) {
        // 0.5.130: while the apply runs only Close answers (it finishes the apply first)
        if (applying && !"close".equals(id)) return;
        if ("close".equals(id)) {
            cancelJob();
            close.run();
        } else if ("analysis".equals(id) && analysis != null) {
            cancelJob();
            analysis.run();
        } else if (setup) {
            if ("plan".equals(id)) {
                setup = false;
                failed = false;
                job = null;
                try {
                    prep = new JAOFleetApply.Prep();
                } catch (Throwable t) {
                    Global.getLogger(JAOFleetPanel.class).error("Auto Outfitting: Optimize fleet couldn't read the stored ships and shops in steps", t);
                    prep = null;
                    job = starter.get();
                }
                rebuild();
            } else if ("budgetDown".equals(id) || "budgetUp".equals(id)) {
                JAOFleetOptions.stepBudget("budgetUp".equals(id) ? 1 : -1);
                etaKeep = true;
                rebuild();
            } else if ("storage".equals(id) && storageBox != null) JAOFleetOptions.set(JAOFleetOptions.USE_STORAGE, storageBox.isChecked());
            else if ("stored".equals(id) && storedBox != null) JAOFleetApply.setStripStored(storedBox.isChecked());
            else if ("legal".equals(id) && legalBox != null) JAOFleetOptions.set(JAOFleetOptions.BUY_LEGAL, legalBox.isChecked());
            else if ("black".equals(id) && blackBox != null) JAOFleetOptions.set(JAOFleetOptions.BUY_BLACK, blackBox.isChecked());
            else if ("smods".equals(id) && smodsBox != null) JAOFleetOptions.set(JAOFleetOptions.SMODS, smodsBox.isChecked());
            else if ("change".equals(id) && changeBox != null) JAOFleetOptions.set(JAOFleetOptions.CHANGE_SMODS, changeBox.isChecked());
            else if ("repair".equals(id) && repairBox != null) JAOFleetOptions.set(JAOFleetOptions.REPAIR, repairBox.isChecked());
            else if (id instanceof String && ((String) id).startsWith("pick:") && pickBoxes.containsKey(id))
                JAOFleetOptions.setRepairPick(((String) id).substring(5), pickBoxes.get(id).isChecked());
            else if (repairBoxes != null && java.util.Arrays.asList(REPAIR_IDS).contains(id)) {
                int i = java.util.Arrays.asList(REPAIR_IDS).indexOf(id);
                JAOFleetOptions.set(REPAIR_KEYS[i], repairBoxes[i].isChecked());
            }
            else if (typeBoxes != null && java.util.Arrays.asList(TYPE_IDS).contains(id)) {
                int i = java.util.Arrays.asList(TYPE_IDS).indexOf(id);
                JAOFleetOptions.set(TYPE_KEYS[i], typeBoxes[i].isChecked());
            }
            else if ("officers".equals(id) && officersBox != null) JAOFleetApply.setPlaceOfficers(officersBox.isChecked());
            else if ("cores".equals(id) && coresBox != null) JAOCores.setPlace(coresBox.isChecked());
            else if ("augments".equals(id) && augmentsBox != null) JAOAugments.setPlace(augmentsBox.isChecked());
            else if ("alterations".equals(id) && alterationsBox != null) JAOAlterations.setPlace(alterationsBox.isChecked());
            else if ("upgrades".equals(id) && upgradesBox != null) JAOFleetOptions.set(JAOUpgrades.BUY, upgradesBox.isChecked());
            else if ("upMaterials".equals(id) && upMaterialsBox != null) JAOFleetOptions.set(JAOUpgrades.MATERIALS, upMaterialsBox.isChecked());
            else if ("upOverclock".equals(id) && upOverclockBox != null) JAOFleetOptions.set(JAOUpgrades.OVERCLOCK, upOverclockBox.isChecked());
            else if ("upQuality".equals(id) && upQualityBox != null) JAOFleetOptions.set(JAOUpgrades.QUALITY_ON, upQualityBox.isChecked());
            else if ("upFill".equals(id) && upFillBox != null) JAOFleetOptions.set(JAOUpgrades.FILL, upFillBox.isChecked());
            else if ("fabAugments".equals(id) && fabBox != null) JAOFleetOptions.set(JAOAugments.FABRICATE, fabBox.isChecked());
            else if (upTypeBoxes != null && java.util.Arrays.asList(UP_IDS).contains(id)) {
                int i = java.util.Arrays.asList(UP_IDS).indexOf(id);
                JAOFleetOptions.set(UP_KEYS[i], upTypeBoxes[i].isChecked());
            }
            else if ("specialists".equals(id) && specialistBox != null) JAOFleetOptions.set(JAOSpecialists.PICK, specialistBox.isChecked());
            else if ("traits".equals(id) && traitsBox != null) JAOFleetOptions.set(JAOTraits.ANSWER, traitsBox.isChecked());
            else if ("reverse".equals(id) && reverseBox != null) JAOFleetOptions.set(JAOFleetOptions.REVERSE, reverseBox.isChecked());
        } else if ("settings".equals(id)) {
            // after Apply the plan is spent; either way the settings come back and Plan fleet starts over
            cancelJob();
            setup = true;
            failed = false;
            rebuild();
        } else if ("apply".equals(id) && apply != null && apply.isEnabled() && job != null) {
            // 0.5.130: a few ships a frame from advance(); the button stays off, so a second click does nothing
            apply.setEnabled(false);
            applying = true;
            sinceApply = 0f;
            status("Working on it ...", Misc.getHighlightColor());
        }
    }
}
