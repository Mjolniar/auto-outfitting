package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.fleet.FleetMemberAPI;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Ships the player locked on the refit screen (0.5.21, user 11/11: "It needs to be possible to lock ships from being
 * auto outfitted, somewhere on the main outfitting screen"). Optimize fleet and Order fleet weapons leave a locked ship
 * as it is and don't use what it carries; it still counts toward the fleet's balance. The Autofit button's Optimal fit
 * still works on it (the player picks it for that one ship).
 *
 * Stored as fleet member ids in a plain HashSet in the sector's persistent data, so a save never needs this mod.
 */
final class JAOLocks {
    private JAOLocks() { }

    static final String KEY = "jao_locked";

    @SuppressWarnings("unchecked")
    private static Set<String> ids(boolean create) {
        if (Global.getSector() == null) return null;
        Map<String, Object> data = Global.getSector().getPersistentData();
        Object o = data.get(KEY);
        if (o instanceof Set) return (Set<String>) o;
        if (!create) return null;
        Set<String> s = new HashSet<>();
        data.put(KEY, s);
        return s;
    }

    /**
     * 0.5.141: the ids of every ship the player may have: the fleet, the ships stored in any submarket of any market (the
     * economy's markets and the ones on entities outside it, such as abandoned stations), and the ships of every fleet in
     * the sector (a detachment another mod flies for the player). Null when it can't be read.
     */
    static Set<String> ownedShipIds() {
        try {
            Set<String> out = new HashSet<>();
            for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) if (m != null && m.getId() != null) out.add(m.getId());
            Map<com.fs.starfarer.api.campaign.econ.MarketAPI, Boolean> markets = new java.util.IdentityHashMap<>();
            for (com.fs.starfarer.api.campaign.econ.MarketAPI mk : Global.getSector().getEconomy().getMarketsCopy()) if (mk != null) markets.put(mk, true);
            for (com.fs.starfarer.api.campaign.LocationAPI loc : Global.getSector().getAllLocations()) {
                for (com.fs.starfarer.api.campaign.SectorEntityToken e : loc.getAllEntities()) if (e != null && e.getMarket() != null) markets.put(e.getMarket(), true);
                for (com.fs.starfarer.api.campaign.CampaignFleetAPI f : loc.getFleets()) {
                    if (f == null || f.getFleetData() == null) continue;
                    for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) if (m != null && m.getId() != null) out.add(m.getId());
                }
            }
            for (com.fs.starfarer.api.campaign.econ.MarketAPI mk : markets.keySet()) {
                for (com.fs.starfarer.api.campaign.econ.SubmarketAPI sm : mk.getSubmarketsCopy()) {
                    com.fs.starfarer.api.campaign.CargoAPI c = sm == null ? null : sm.getCargoNullOk();
                    com.fs.starfarer.api.campaign.FleetDataAPI ships = c == null ? null : c.getMothballedShips();
                    if (ships == null) continue;
                    for (FleetMemberAPI m : ships.getMembersListCopy()) if (m != null && m.getId() != null) out.add(m.getId());
                }
            }
            return out;
        } catch (Throwable t) {
            Global.getLogger(JAOLocks.class).warn("Auto Outfitting: couldn't list the player's ships; old lock and s-mod wait entries stay", t);
            return null;
        }
    }

    /** 0.5.141: on game load, the locks and s-mod waits of ships the player no longer has are dropped. */
    static void prune() {
        try {
            if (Global.getSector() == null || Global.getSector().getPlayerFleet() == null) return;
            Set<String> locks = ids(false);
            Object waits = Global.getSector().getPersistentData().get(JAOSMods.WAITS);
            boolean anyWaits = waits instanceof Map && !((Map<?, ?>) waits).isEmpty();
            if ((locks == null || locks.isEmpty()) && !anyWaits) return;
            Set<String> owned = ownedShipIds();
            if (owned == null) return;
            int[] n = keepOwned(locks, anyWaits ? (Map<?, ?>) waits : null, owned);
            if (n[0] + n[1] > 0) Global.getLogger(JAOLocks.class).info("Auto Outfitting: dropped " + n[0] + " locks and " + n[1] + " s-mod waits of ships no longer owned");
        } catch (Throwable t) {
            Global.getLogger(JAOLocks.class).warn("Auto Outfitting: couldn't drop old lock and s-mod wait entries", t);
        }
    }

    /** Keeps the entries whose ship id is owned; returns how many locks and waits were dropped. */
    static int[] keepOwned(Set<String> locks, Map<?, ?> waits, Set<String> owned) {
        int[] n = new int[2];
        if (locks != null) { int had = locks.size(); locks.retainAll(owned); n[0] = had - locks.size(); }
        if (waits != null) { int had = waits.size(); waits.keySet().retainAll(owned); n[1] = had - waits.size(); }
        return n;
    }

    static boolean locked(FleetMemberAPI m) {
        if (m == null || m.getId() == null) return false;
        Set<String> s = ids(false);
        return s != null && s.contains(m.getId());
    }

    /** Locks an unlocked ship or unlocks a locked one; returns the new state. */
    static boolean toggle(FleetMemberAPI m) {
        if (m == null || m.getId() == null) return false;
        Set<String> s = ids(true);
        if (s == null) return false;
        boolean now = !s.remove(m.getId());
        if (now) s.add(m.getId());
        Global.getLogger(JAOLocks.class).info("Auto Outfitting: " + name(m) + (now ? " locked" : " unlocked") + " (" + s.size() + " locked)");
        return now;
    }

    static String name(FleetMemberAPI m) {
        String n = m.getShipName();
        return (n == null || n.isEmpty() ? m.getHullSpec().getHullName() : n) + " (" + m.getHullSpec().getNameWithDesignationWithDashClass() + ")";
    }
}
