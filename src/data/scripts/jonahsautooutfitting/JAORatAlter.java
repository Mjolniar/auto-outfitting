package data.scripts.jonahsautooutfitting;

import assortment_of_things.abyss.hullmods.BaseAlteration;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;

/**
 * Random Assortment of Things' own alteration rules (BaseAlteration), as its Alteration button on the refit screen asks
 * them. Only touched through JAOAlterations when assortment_of_things is enabled, so the mod runs without RAT.
 */
final class JAORatAlter {
    private JAORatAlter() { }

    private static BaseAlteration of(String id) {
        Object e = Global.getSettings().getHullModSpec(id).getEffect();
        return e instanceof BaseAlteration ? (BaseAlteration) e : null;
    }

    /** Throws if RAT's alteration class isn't what this was built against. */
    static void probe() {
        BaseAlteration.class.getName();
    }

    static boolean canInstall(String id, FleetMemberAPI m, ShipVariantAPI v, MarketAPI market) {
        BaseAlteration a = of(id);
        return a != null && a.canInstallAlteration(m, v, market);
    }

    static boolean canRemove(String id, FleetMemberAPI m, ShipVariantAPI v, MarketAPI market) {
        BaseAlteration a = of(id);
        return a != null && a.canUninstallAlteration(m, v, market);
    }

    static void removed(String id, FleetMemberAPI m, ShipVariantAPI v, MarketAPI market) {
        BaseAlteration a = of(id);
        if (a != null) a.onAlterationRemove(m, v, market);
    }
}
