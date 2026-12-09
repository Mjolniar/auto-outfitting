package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;

/**
 * The mod id is JAOSettings.MOD since 0.5.121; it was JAOSettings.ALT_MOD before 0.5.118 and in 0.5.120. LunaLib keeps
 * a mod's values in saves/common/LunaSettings/(mod id).json, so the values saved under the other id are copied to this
 * id's file once, with no message. LunaLib may have written this id's file with defaults earlier in the same start, so
 * the copy replaces it; the marker file keeps a later start from copying again. The other file stays where it is.
 *
 * One case is left alone: a player who went from 0.5.118 or 0.5.119 straight to this version already has the newest
 * values under this id (those versions wrote FORWARD; 0.5.120 wrote BACK when it copied them the other way).
 */
final class JAOIdCarry {
    static final String ALT = "LunaSettings/" + JAOSettings.ALT_MOD + ".json", OWN = "LunaSettings/" + JAOSettings.MOD + ".json";
    static final String DONE = "jao_id_moved.json", FORWARD = "jao_id_carried.json", BACK = "jao_id_back.json";

    private JAOIdCarry() { }

    /** Copy once, when the other file holds something and this id's file is not already the newer one. */
    static boolean shouldCopy(boolean done, boolean altExists, String altText, boolean forward, boolean back) {
        if (done || !altExists || altText == null || altText.trim().length() <= 2) return false;
        return !(forward && !back);
    }

    /** True when values were copied in this start. */
    static boolean run() {
        try {
            if (Global.getSettings().fileExistsInCommon(DONE)) return false;
            boolean alt = Global.getSettings().fileExistsInCommon(ALT);
            String text = alt ? Global.getSettings().readTextFileFromCommon(ALT) : null;
            boolean copy = shouldCopy(false, alt, text, Global.getSettings().fileExistsInCommon(FORWARD), Global.getSettings().fileExistsInCommon(BACK));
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
