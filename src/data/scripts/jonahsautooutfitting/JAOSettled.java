package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;

import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

/**
 * Placements that stay settled between Optimize fleet runs (0.5.137). The first run changes fits and s-mods, so the next
 * one scored the same officers, AI cores and alterations a little differently and moved some of them back (log 12/16:
 * Chiron Elektra to another ship and back, six alterations changed). After Apply the state that placement left is kept in the
 * save as text. While nothing in it has changed (the ships, their s-mods, the officers and their skills, the items to place,
 * who and what is on which ship), the next run moves nothing. Anything new, or a change made by hand, opens it again.
 */
final class JAOSettled {
    static final String OFFICERS = "jao_settledOfficers", CORES = "jao_settledCores", ALTERATIONS = "jao_settledAlterations";

    private JAOSettled() { }

    static boolean same(String key, String state) {
        try { return state != null && state.equals(Global.getSector().getPersistentData().get(key)); } catch (Throwable t) { return false; }
    }

    static void keep(String key, String state) {
        try { Global.getSector().getPersistentData().put(key, state); } catch (Throwable ignored) { }
    }

    /** A ship's line: its id, what placement put on it, and its s-mods. */
    static String ship(FleetMemberAPI m, String placed) {
        return m.getId() + "=" + placed + new TreeSet<>(m.getVariant().getSMods());
    }

    static String person(PersonAPI p) {
        if (p == null || p.isDefault()) return "-";
        return (p.getAICoreId() != null ? p.getAICoreId() : p.getId()) + ":" + JAOOptimizer.skillSig(p.getStats());
    }

    /** The lines in a fixed order, and the player's own skills (fleet skills change what every ship is worth). */
    static String state(Collection<String> lines) {
        return new TreeSet<>(lines) + " player " + JAOOptimizer.skillSig(Global.getSector().getPlayerStats());
    }

    /** The ships of this list that are still in the fleet. */
    static List<FleetMemberAPI> inFleet(List<FleetMemberAPI> ships) {
        List<FleetMemberAPI> l = new java.util.ArrayList<>(ships);
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        l.retainAll(pf.getFleetData().getMembersListCopy());
        return l;
    }
}
