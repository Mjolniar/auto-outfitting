package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;

/**
 * Loads the options at startup and on every save load (LunaLib has loaded its settings by then, whatever order the
 * mods start in), and registers the campaign plugin that hands the refit screen our autofit plugin. The temporary
 * Optimal goals are purged on load and before every save, so a save never depends on this mod.
 */
public class JAOModPlugin extends BaseModPlugin {
    /** Two enabled copies of the mod each make a plugin from this class. Only the first one does the work. */
    private static JAOModPlugin first;
    private boolean mine() { if (first == null) first = this; return first == this; }

    @Override
    public void onApplicationLoad() {
        if (!mine()) {
            Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: two copies of the mod are enabled; the game runs it from one of them");
            return;
        }
        // values saved under the other mod id (JAOIdCarry), before anything reads the settings
        boolean carried = JAOIdCarry.run();
        try { if (carried && JAOSettings.luna()) JAOLuna.reread(); }
        catch (Throwable t) { Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: LunaLib did not reread the copied settings", t); }
        try { if (JAOSettings.luna()) JAOLuna.register(); }
        catch (Throwable t) { Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: LunaLib link failed; using " + JAOSettings.FILE, t); }
        JAOSettings.load();
        // 0.5.97: phase reads before any ship is made (a mod's mode hullmods rewrite shared hull specs later)
        try { JAOShip.cachePhase(); }
        catch (Throwable t) { Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: couldn't read the phase hulls at load", t); }
        // 0.5.128 (log 12/11: 0.8 s inside the first Optimize fleet click of a game session): the merged modSettings are read here
        try { JAOCompat.warm(); }
        catch (Throwable t) { Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: couldn't read the merged modSettings at load", t); }
    }

    @Override
    public void onGameLoad(boolean newGame) {
        if (!mine()) return;
        JAOOptimizer.memoClear();
        JAOFleetPlan.keptClear();
        JAOPreview.clear();
        JAOLocks.prune();
        if (!JAOSettings.load()) {
            Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: LunaLib settings not loaded; using " + JAOSettings.FILE);
            JAOSettings.load(false);
        }
        JAOGoals.removeAll();
        JAORatings.reset();
        JAOFleetApply.purgeBlankLpcs();
        JAOCompat.purgeLpcs();
        try { JAOCompat.warmLegal(); } catch (Throwable t) { Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: couldn't read the obtainable weapons and wings at load", t); }
        Global.getSector().registerPlugin(new JAOCampaignPlugin());
        Global.getSector().addTransientScript(new JAOCleanup());
        Global.getSector().addTransientScript(new JAOScreenButton());
        Global.getLogger(JAOModPlugin.class).info("Auto Outfitting: " + JAOSettings.summary());
        publishStatus();
    }

    /**
     * One status line for Auto Colonies' Diagnostics page, in sector memory under "$jonahs_status_" + mod id,
     * so neither mod needs the other's classes. Written on load and whenever the settings change.
     */
    static void publishStatus() {
        // both ids: a reader may look under either
        try {
            String line = "on: " + JAOSettings.summary();
            Global.getSector().getMemoryWithoutUpdate().set("$jonahs_status_" + JAOSettings.MOD, line);
            Global.getSector().getMemoryWithoutUpdate().set("$jonahs_status_" + JAOSettings.ALT_MOD, line);
        }
        catch (Throwable ignored) { }   // no sector yet (title screen); the next game load writes it
    }

    @Override
    public void beforeGameSave() {
        if (!mine()) return;
        JAOGoals.removeAll();
        JAOFleetApply.purgeBlankLpcs();
        JAOCompat.purgeLpcs();
    }
}
