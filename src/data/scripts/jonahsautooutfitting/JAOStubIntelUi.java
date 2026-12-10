package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.impl.campaign.intel.misc.MapMarkerIntel;
import com.fs.starfarer.api.ui.IntelUIAPI;

import java.util.List;

/**
 * An intel screen that isn't there (0.5.122): an intel item's own button handler can be run with no intel screen open
 * (JAOLegends presses a trait suggestion's buttons). Every call does nothing.
 */
final class JAOStubIntelUi implements IntelUIAPI {
    @Override public void updateUIForItem(IntelInfoPlugin plugin) { }
    @Override public void recreateIntelUI() { }
    @Override public void showDialog(SectorEntityToken target, String trigger) { }
    @Override public void showDialog(SectorEntityToken target, InteractionDialogPlugin plugin) { }
    @Override public void showEditIntelMarkerDialog(MapMarkerIntel intel) { }
    @Override public void updateIntelList() { }
    @Override public void updateIntelList(boolean retainCurrentSelection) { }
    @Override public void updateIntelList(boolean retainCurrentSelection, List<IntelInfoPlugin> items) { }
    @Override public void selectItem(IntelInfoPlugin plugin) { }
    @Override public boolean isShowingCustomIntelSubset() { return false; }
    @Override public void showOnMap(SectorEntityToken token) { }
    @Override public void saveSmallDescScrollState() { }
    @Override public void restoreSmallDescScrollState() { }
}
