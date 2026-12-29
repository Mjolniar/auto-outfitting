package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.characters.MutableCharacterStatsAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.plugins.impl.CoreAutofitPlugin;

import java.util.List;

/**
 * The game's own autofit for every ordinary goal; our optimizer when the goal is one of our Optimal entries, or for
 * any goal while the "Optimal fit for every goal" box is ticked (for hulls whose 4 goal slots are all taken).
 * Extends CoreAutofitPlugin so the panel keeps its checkboxes (cargo, storage, market, black market, strip ...),
 * the credit cost of bought ordnance (fittedWeapons/fittedFighters, polled every frame) and officer auto-assign.
 * The dialog runs doFit on every goal click and option toggle (preview) and again on Confirm with the same seed,
 * so the optimizer must be deterministic and fast.
 */
public class JAOAutofitPlugin extends CoreAutofitPlugin {
    public JAOAutofitPlugin(PersonAPI fleetCommander) {
        super(fleetCommander);
        options.add(new AutofitOption(JAOGoals.OPTION, "Optimal fit for every goal", false,
                "With this ticked, Auto Outfitting builds the strongest loadout it can from what you have, no matter which goal you click. "
                        + "It's mainly for ships whose four goal slots are all taken up, otherwise just pick the Optimal goal."));
        options.add(new AutofitOption(SMODS, "Build in s-mods (story points, permanent)", false,
                "With an Optimal fit, it'll also build in the hullmods that make the ship strongest, and it checks each one by re-fitting "
                        + "the whole ship around it. It spends one story point per s-mod, and only when you hit Confirm (the preview never spends any). "
                        + "Limits, minimum gain, waiting for better hullmods and the story point reserve are all in the mod's settings."));
    }

    /**
     * 0.5.71: for Auto Colonies' station fits (Global.getSettings().getInstanceOfScript; the game has no public plugin
     * picker). No fleet commander: vent and capacitor limits are the base ones, OP costs carry no skill bonuses, and
     * s-mods stay off unless jao_build_smods is ticked.
     */
    public JAOAutofitPlugin() {
        this(null);
    }

    static final String SMODS = "jao_build_smods";

    @Override
    public void doFit(ShipVariantAPI current, ShipVariantAPI target, int maxSMods, AutofitPluginDelegate delegate) {
        // 0.5.101: the game's fit calls doFit again for each module with fittingModule set; those stay the game's fit
        // (the Optimal fit does its own modules, and clearing the bought-gear records here would drop earlier modules')
        if (fittingModule) {
            super.doFit(current, target, maxSMods, delegate);
            return;
        }
        // 0.5.79: the game's own fit (below) also fits a shared module variant in place once it is marked as a refit
        JAOOptimizer.restoreModules(current);
        JAOStyle style = null;
        if (JAOSettings.enabled) {
            style = JAOGoals.styleOf(target);
            if (style == null && isChecked(JAOGoals.OPTION)) style = JAOSettings.style;
        }
        if (style == null) {
            try { JAOPreview.otherGoal(this); } catch (Throwable ignored) { }
            super.doFit(current, target, maxSMods, delegate);
            return;
        }
        // 0.5.133: the dialog's preview runs in frame steps (JAOPreview); this call then returns with the loadout as it is
        try {
            final JAOStyle fitStyle = style;
            if (JAOPreview.take(this, previewSig(current, target, maxSMods, delegate, style), () -> {
                final ShipVariantAPI work = current.clone();
                return () -> {
                    fittedWeapons.clear();
                    fittedFighters.clear();
                    new JAOOptimizer(this, work, maxSMods, delegate, fitStyle).run();
                };
            })) return;
        } catch (Throwable t) {
            if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
            JAOPreview.enabled = false;
            Global.getLogger(JAOAutofitPlugin.class).warn("Auto Outfitting: the preview fit couldn't run in frame steps; it runs in one step for this session", t);
        }
        ShipVariantAPI before = null;
        try { before = current.clone(); }
        catch (Throwable t) { Global.getLogger(JAOAutofitPlugin.class).warn("Auto Outfitting: couldn't copy " + current.getHullSpec().getHullId() + "'s loadout before the Optimal fit", t); }
        JAOOptimizer fit = null;
        try {
            fittedWeapons.clear();
            fittedFighters.clear();
            fit = new JAOOptimizer(this, current, maxSMods, delegate, style);
            fit.run();
            saveAfterStory(fit, current);
        } catch (Throwable t) {
            // 0.5.93: a cancelled station fit (startFit) just ends
            if (t instanceof JAOCoop.Cancelled) { saveAfterStory(fit, current); throw (JAOCoop.Cancelled) t; }
            // never leave the player with a half-stripped ship: log it and fall back to the game's fit of a stock goal,
            // or (0.5.60, a hull with no stock goal) of the loadout it had
            Global.getLogger(JAOAutofitPlugin.class).error("Auto Outfitting: Optimal fit failed for "
                    + current.getHullSpec().getHullId() + "; using the game's autofit", t);
            ShipVariantAPI fallback = JAOGoals.styleOf(target) == null ? target : JAOGoals.stockGoal(current.getHullSpec().getHullId());
            if (fallback == null) fallback = before;
            if (fallback != null) {
                // 0.5.111: gear the Optimal fit already took from a market stays charged when it is still on the ship
                // after the game's fit (that fit clears the records first; a slot it fills again records its own)
                java.util.Map<String, AvailableWeapon> boughtW = new java.util.HashMap<>();
                java.util.Map<String, AvailableFighter> boughtF = new java.util.HashMap<>();
                for (java.util.Map.Entry<String, AvailableWeapon> e : fittedWeapons.entrySet()) if (e.getValue() != null && e.getValue().getSubmarket() != null) boughtW.put(e.getKey(), e.getValue());
                for (java.util.Map.Entry<String, AvailableFighter> e : fittedFighters.entrySet()) if (e.getValue() != null && e.getValue().getSubmarket() != null) boughtF.put(e.getKey(), e.getValue());
                fittedWeapons.clear();
                fittedFighters.clear();
                // 0.5.141: a second failure, in the game's fit, ends here too (the ship stays as that fit left it)
                try { super.doFit(current, fallback, maxSMods, delegate); }
                catch (Throwable t3) {
                    if (t3 instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t3;
                    Global.getLogger(JAOAutofitPlugin.class).error("Auto Outfitting: the game's autofit failed too for " + current.getHullSpec().getHullId(), t3);
                }
                try {
                    // 0.5.113: the ship and its modules (module records carry the module variant's id)
                    java.util.List<ShipVariantAPI> vs = new java.util.ArrayList<>();
                    vs.add(current);
                    for (String ms : current.getStationModules().keySet()) { ShipVariantAPI mv = current.getModuleVariant(ms); if (mv != null) vs.add(mv); }
                    for (ShipVariantAPI v : vs) {
                        String prefix = v.getHullVariantId() + "_";
                        for (java.util.Map.Entry<String, AvailableWeapon> e : boughtW.entrySet()) {
                            if (!e.getKey().startsWith(prefix)) continue;
                            String slot = e.getKey().substring(prefix.length());
                            if (e.getValue().getId().equals(v.getWeaponId(slot))) fittedWeapons.putIfAbsent(e.getKey(), e.getValue());
                        }
                        for (java.util.Map.Entry<String, AvailableFighter> e : boughtF.entrySet()) {
                            if (!e.getKey().startsWith(prefix)) continue;
                            int bay;
                            try { bay = Integer.parseInt(e.getKey().substring(prefix.length())); } catch (NumberFormatException n) { continue; }
                            if (e.getValue().getId().equals(v.getWingId(bay))) fittedFighters.putIfAbsent(e.getKey(), e.getValue());
                        }
                    }
                } catch (Throwable t2) {
                    Global.getLogger(JAOAutofitPlugin.class).warn("Auto Outfitting: couldn't keep the purchase records after the fallback fit", t2);
                }
            }
            saveAfterStory(fit, current);
        }
    }

    /**
     * 0.5.141: a Confirm that spent story points on s-mods saves the ship, as the game's own s-mod dialog does. The fit was
     * on the refit screen's working loadout only, and Undo dropped the s-mods while the story points stayed spent.
     */
    private static void saveAfterStory(JAOOptimizer fit, ShipVariantAPI current) {
        if (fit == null || !fit.storySpent) return;
        fit.storySpent = false;
        if (!JAOScreenButton.saveShown()) {
            Global.getLogger(JAOAutofitPlugin.class).warn("Auto Outfitting: story points were spent on s-mods for "
                    + current.getHullSpec().getHullId() + " and the refit screen was not found; the ship was not saved");
        }
    }

    /** 0.5.133: what a preview request is: the ship and its loadout, the goal, the style, the boxes and the settings. */
    private String previewSig(ShipVariantAPI current, ShipVariantAPI target, int maxSMods, AutofitPluginDelegate delegate, JAOStyle style) {
        String member = "-";
        try { if (delegate.getFleetMember() != null) member = String.valueOf(delegate.getFleetMember().getId()); } catch (Throwable ignored) { }
        return member + " " + JAOFleetPlan.variantSig(current) + " goal " + (target == null ? "-" : target.getHullVariantId() + "/" + target.getDisplayName())
                + " " + style + " " + maxSMods + " " + optionSig() + " " + JAOSettings.loads;
    }

    /** 0.5.133: the Autofit dialog asks for this every frame while it is open; a preview fit in frame steps gets its slice here. */
    @Override
    public int getCreditCost() {
        try { JAOPreview.tick(this); }
        catch (Throwable t) {
            if (t instanceof JAOCoop.Cancelled) throw (JAOCoop.Cancelled) t;
            JAOPreview.enabled = false;
            Global.getLogger(JAOAutofitPlugin.class).warn("Auto Outfitting: a preview fit step failed; preview fits run in one step for this session", t);
        }
        return super.getCreditCost();
    }

    /**
     * 0.5.93: Auto Colonies' station fits without freezing the game (called by name, game API and JDK types only).
     * startFit returns a job that runs doFit with no s-mods on its own thread, in turns with the game's thread
     * (JAOCoop). stepFit gives it about budgetMs on the game thread and returns true once it ended. fitError is null
     * after a fit that finished; else the error, or the reason it stopped (cancelFit, or no stepFit for 30 s).
     * The variant is fitted in place: pass a working copy and use it only after stepFit returned true and fitError is
     * null. The job holds a thread, so it must not go into a save. One job at a time per plugin.
     */
    public Object startFit(ShipVariantAPI variant, ShipVariantAPI target, AutofitPluginDelegate delegate) {
        return new JAOCoop.Job(() -> doFit(variant, target, 0, delegate), "Auto Outfitting station fit");
    }

    public boolean stepFit(Object job, long budgetMs) {
        return ((JAOCoop.Job) job).step(budgetMs);
    }

    public Throwable fitError(Object job) {
        return ((JAOCoop.Job) job).error();
    }

    public void cancelFit(Object job) {
        ((JAOCoop.Job) job).cancel();
    }

    // CoreAutofitPlugin keeps these protected; the optimizer records what it bought through them.
    void recordWeapon(String key, AvailableWeapon w) { fittedWeapons.put(key, w); }
    void recordFighter(String key, AvailableFighter f) { fittedFighters.put(key, f); }
    MutableCharacterStatsAPI stats() { return stats; }
    List<AvailableWeapon> weapons(AutofitPluginDelegate delegate) { return getWeapons(delegate); }
    List<AvailableFighter> fighters(AutofitPluginDelegate delegate) { return getFighters(delegate); }
    boolean option(String id) { return isChecked(id); }

    /** 0.5.95: every box of the panel as id=ticked (JAOOptimizer.Memo key). */
    String optionSig() {
        StringBuilder sb = new StringBuilder();
        for (AutofitOption o : options) sb.append(o.id).append('=').append(o.checked).append(' ');
        return sb.toString();
    }
}
