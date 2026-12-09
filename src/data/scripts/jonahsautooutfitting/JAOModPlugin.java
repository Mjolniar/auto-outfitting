package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;

/**
 * Loads the options at startup and on every save load (LunaLib has loaded its settings by then, whatever order the
 * mods start in), and registers the campaign plugin that hands the refit screen our autofit plugin. The temporary
 * Optimal goals are purged on load and before every save, so a save never depends on this mod.
 */
public class JAOModPlugin extends BaseModPlugin {
    @Override
    public void onApplicationLoad() {
        // 0.5.118: a mod manager can keep the copy with the old mod id next to this one; both hold the same classes
        if (Global.getSettings().getModManager().isModEnabled(JAOSettings.OLD_MOD))
            throw new RuntimeException("Auto Outfitting is enabled twice. Its mod id changed from " + JAOSettings.OLD_MOD + " to " + JAOSettings.MOD
                    + ": untick or delete the older copy, then start the game again.");
        // 0.5.118: the values saved under the old mod id, before anything reads the new ones
        boolean carried = JAOIdCarry.run();
        try { if (carried && JAOSettings.luna()) JAOLuna.reread(); }
        catch (Throwable t) { Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: LunaLib did not reread the copied settings", t); }
        try { if (JAOSettings.luna()) JAOLuna.register(); }
        catch (Throwable t) { Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: LunaLib link failed; using " + JAOSettings.FILE, t); }
        JAOSettings.load();
        // 0.5.97: phase reads before any ship is made (a mod's mode hullmods rewrite shared hull specs later)
        try { JAOShip.cachePhase(); }
        catch (Throwable t) { Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: couldn't read the phase hulls at load", t); }
    }

    @Override
    public void onGameLoad(boolean newGame) {
        JAOOptimizer.memoClear();
        if (!JAOSettings.load()) {
            Global.getLogger(JAOModPlugin.class).warn("Auto Outfitting: LunaLib settings not loaded; using " + JAOSettings.FILE);
            JAOSettings.load(false);
        }
        JAOGoals.removeAll();
        JAORatings.reset();
        JAOFleetApply.purgeBlankLpcs();
        JAOCompat.purgeLpcs();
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
        // both ids: a reader may look under the id the mod had before 0.5.118
        try {
            String line = "on: " + JAOSettings.summary();
            Global.getSector().getMemoryWithoutUpdate().set("$jonahs_status_" + JAOSettings.MOD, line);
            Global.getSector().getMemoryWithoutUpdate().set("$jonahs_status_" + JAOSettings.OLD_MOD, line);
        }
        catch (Throwable ignored) { }   // no sector yet (title screen); the next game load writes it
    }

    @Override
    public void beforeGameSave() {
        JAOGoals.removeAll();
        JAOFleetApply.purgeBlankLpcs();
        JAOCompat.purgeLpcs();
    }
}
