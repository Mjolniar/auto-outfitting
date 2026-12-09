package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;

/**
 * 0.5.118: the mod id changed from jonahs_auto_outfitting to auto_outfitting. LunaLib keeps a mod's values in
 * saves/common/LunaSettings/(mod id).json, so the values saved under the old id are copied to the new name once.
 * LunaLib may have written the new file with defaults earlier in the same start, so the copy replaces it; the
 * marker file keeps a later start from copying again. The old file stays where it is.
 */
final class JAOIdCarry {
    static final String OLD = "LunaSettings/" + JAOSettings.OLD_MOD + ".json", NEW = "LunaSettings/" + JAOSettings.MOD + ".json";
    static final String DONE = "jao_id_carried.json";

    private JAOIdCarry() { }

    /** Copy only on the first start with the new id, and only when the old file is there with something in it. */
    static boolean shouldCopy(boolean done, boolean oldExists, String oldText) {
        return !done && oldExists && oldText != null && oldText.trim().length() > 2;
    }

    /** True when the old values were copied in this start. */
    static boolean run() {
        try {
            if (Global.getSettings().fileExistsInCommon(DONE)) return false;
            boolean old = Global.getSettings().fileExistsInCommon(OLD);
            String text = old ? Global.getSettings().readTextFileFromCommon(OLD) : null;
            boolean copy = shouldCopy(false, old, text);
            if (copy) Global.getSettings().writeTextFileToCommon(NEW, text);
            Global.getSettings().writeTextFileToCommon(DONE, "{\"from\":\"" + JAOSettings.OLD_MOD + "\",\"copied\":" + copy + "}");
            if (copy) Global.getLogger(JAOIdCarry.class).info("Auto Outfitting: LunaLib settings copied from " + JAOSettings.OLD_MOD + " to " + JAOSettings.MOD);
            return copy;
        } catch (Throwable t) {
            Global.getLogger(JAOIdCarry.class).warn("Auto Outfitting: couldn't copy the LunaLib settings saved under " + JAOSettings.OLD_MOD, t);
            return false;
        }
    }
}
