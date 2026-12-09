package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;

/**
 * 0.5.118 and 0.5.119 used another mod id (JAOSettings.ALT_MOD); 0.5.120 went back. LunaLib keeps a mod's values in
 * saves/common/LunaSettings/(mod id).json, so values saved by those two versions are copied back to this id's file
 * once. That file may hold older values or the defaults LunaLib wrote earlier in the same start, so the copy
 * replaces it; the marker file keeps a later start from copying again. The other file stays where it is.
 */
final class JAOIdCarry {
    static final String ALT = "LunaSettings/" + JAOSettings.ALT_MOD + ".json", OWN = "LunaSettings/" + JAOSettings.MOD + ".json";
    static final String DONE = "jao_id_back.json";

    private JAOIdCarry() { }

    /** Copy only once, and only when the other file is there with something in it. */
    static boolean shouldCopy(boolean done, boolean altExists, String altText) {
        return !done && altExists && altText != null && altText.trim().length() > 2;
    }

    /** True when values were copied in this start. */
    static boolean run() {
        try {
            if (Global.getSettings().fileExistsInCommon(DONE)) return false;
            boolean alt = Global.getSettings().fileExistsInCommon(ALT);
            String text = alt ? Global.getSettings().readTextFileFromCommon(ALT) : null;
            boolean copy = shouldCopy(false, alt, text);
            if (copy) Global.getSettings().writeTextFileToCommon(OWN, text);
            Global.getSettings().writeTextFileToCommon(DONE, "{\"from\":\"" + JAOSettings.ALT_MOD + "\",\"copied\":" + copy + "}");
            if (copy) Global.getLogger(JAOIdCarry.class).info("Auto Outfitting: LunaLib settings copied from " + JAOSettings.ALT_MOD + " to " + JAOSettings.MOD);
            return copy;
        } catch (Throwable t) {
            Global.getLogger(JAOIdCarry.class).warn("Auto Outfitting: couldn't copy the LunaLib settings saved under " + JAOSettings.ALT_MOD, t);
            return false;
        }
    }
}
