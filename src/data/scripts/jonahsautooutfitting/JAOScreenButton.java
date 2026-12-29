package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.CoreUITabId;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.CutStyle;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The "Order weapons for fleet" button on the refit screen itself. LunaLib only lists mod refit buttons behind its small
 * icon by the OP readout, and the game has no API for buttons there, so the screen is read the way LunaLib does: the
 * campaign UI's getCore() (an open dialog's getCoreUI() when docked), its getCurrentTab(), and the panel in it with a
 * public syncWithCurrentVariant() (the refit panel) and getOpDisplay() (the OP readout), all through JAORefl.
 *
 * Every visible element's rectangle is read. The buttons go in the free cells of the game's button grid right of
 * Autofit (0.5.134: Order fleet weapons over Optimize fleet, then Fleet analysis over Lock this ship in the next
 * column); the ones without a free cell go together in one block above the grid, else by the OP readout or along the
 * refit panel's edges (plan). They're added to the refit panel, so they hide with the refit screen. Checked four times a second while the refit tab is open; placed again only when it's gone. The
 * button opens the order (JAOOrderPanel) over the screen. Placements, and what was found while it can't be placed, are
 * logged a few times a session; any error turns it off for the session. Setting "Order weapons for fleet button".
 */
public class JAOScreenButton implements EveryFrameScript {
    static final float W = 200f, H = 24f, GAP = 8f;
    static final String OPEN = "jao_order_open", ANALYSE = "jao_fleet_analysis", OPTIMIZE = "jao_fleet_optimize", LOCK = "jao_lock_ship";
    static final String LOCK_LABEL = "Lock this ship", UNLOCK_LABEL = "Unlock this ship";
    static final Logger LOG = Global.getLogger(JAOScreenButton.class);
    static final String TAG = "Auto Outfitting: refit screen button ";

    private boolean broken;
    private float timer;
    private UIPanelAPI core, refit, overlayHost;
    /** Our buttons on the refit panel: Order fleet weapons, Optimize fleet, Fleet analysis, Lock / Unlock this ship (0.5.21, JAOLocks). */
    private final List<CustomPanelAPI> ours = new ArrayList<>();
    private CustomPanelAPI overlay;
    private ButtonAPI lockButton;
    /** The ship and lock state the lock button's label was last set for. */
    private Object lockShown;
    private Boolean lockStateShown;
    private int reports, placements;
    /** The buttons were placed with Order fleet weapons (the setting can change while the screen is open). */
    private boolean madeWithOrder;
    private String lastReport;

    public boolean isDone() { return false; }
    public boolean runWhilePaused() { return true; }   // the refit screen pauses the game

    public void advance(float amount) {
        if (broken) return;
        timer -= amount;
        if (timer > 0f) return;
        timer = 0.25f;
        try {
            update();
        } catch (Throwable t) {
            broken = true;
            remove();
            closeOrder();
            LOG.warn(TAG + "turned off for this session (LunaLib's refit menu still has it)", t);
        }
    }

    void update() {
        CampaignUIAPI ui = Global.getSector().getCampaignUI();
        if (ui.getCurrentCoreTab() != CoreUITabId.REFIT) {
            remove();
            closeOrder();
            refit = null;
            return;
        }
        UIPanelAPI found = refitPanel(ui);
        if (found == null) { remove(); report("refit panel not found", null, null, null); return; }
        // 0.5.60: "Order weapons for fleet button" off hides only that button; Optimize fleet, Fleet analysis and Lock stay
        boolean order = JAOSettings.productionButton;
        if (!ours.isEmpty() && found == refit && madeWithOrder == order && JAORefl.children(refit).contains(ours.get(0))) { refreshLock(false); return; }   // still in place
        remove();
        madeWithOrder = order;
        refit = found;
        List<UIComponentAPI> leaves = new ArrayList<>();
        collect(refit, leaves, 0);
        float[] op = rectOf(JAORefl.call(refit, "getOpDisplay"));
        float[] autofit = null;
        for (UIComponentAPI c : leaves) {
            String t = text(c);
            if (t != null && t.toLowerCase(Locale.ROOT).contains("autofit")) { autofit = rect(c); break; }
        }
        // the same size as the game's own buttons when the Autofit button is there
        // 0.5.141: an Autofit button with no size gives the default size (a width of 0 never ended the edge walk in anchors())
        boolean sized = autofit != null && autofit[2] >= 2f && autofit[3] >= 2f;
        float w = sized ? autofit[2] : W, h = sized ? autofit[3] : H;
        List<String> ids = new ArrayList<>(Arrays.asList(OPTIMIZE, ANALYSE, LOCK));
        if (order) ids.add(0, OPEN);
        Plan plan = plan(rect(refit), elements(leaves, JAORefl.call(refit, "getShipDisplay")), op, autofit, w, h, ids, screen(true), screen(false));
        if (plan.at.isEmpty()) {
            report("no free spot", leaves, op, autofit);
            // 0.5.60: the whole panel walk again only every 2 s while there's no room
            timer = 2f;
            return;
        }
        PositionAPI rp = refit.getPosition();
        StringBuilder where = new StringBuilder();
        for (String id : ids) {
            float[] at = plan.at.get(id);
            where.append(where.length() > 0 ? ", " : "").append(label(id)).append(at == null ? ": no room" : " at " + box(new float[]{at[0], at[1], w, h}));
            if (at == null) continue;
            CustomPanelAPI b = LOCK.equals(id) ? lockPanel(w, h) : single(w, h, id, label(id));
            refit.addComponent(b).inBL(at[0] - rp.getX(), at[1] - rp.getY());
            ours.add(b);
        }
        refreshLock(true);
        if (placements < 4) {
            placements++;
            LOG.info(TAG + "placement: " + where + (plan.taken.isEmpty() ? "" : "; cells taken: " + String.join(", ", plan.taken))
                    + "; in " + refit.getClass().getName() + " " + box(rect(refit))
                    + "; OP readout " + box(op) + ", Autofit button " + box(autofit) + ", screen " + Math.round(screen(true)) + "x"
                    + Math.round(screen(false)) + "; buttons " + buttons(leaves));
        }
    }

    static String label(String id) {
        return OPEN.equals(id) ? "Order fleet weapons" : OPTIMIZE.equals(id) ? "Optimize fleet" : ANALYSE.equals(id) ? "Fleet analysis" : LOCK_LABEL;
    }

    /** The refit panel: in the current tab of the dialog's core UI (docked) or the campaign's. Remembers that core. */
    UIPanelAPI refitPanel(CampaignUIAPI ui) {
        UIPanelAPI[] at = locate(ui);
        if (at == null) return null;
        core = at[0];
        return at[1];
    }

    /** The core UI and the refit panel in its current tab, or null. */
    static UIPanelAPI[] locate(CampaignUIAPI ui) {
        List<Object> cores = new ArrayList<>();
        InteractionDialogAPI dialog = ui.getCurrentInteractionDialog();
        if (dialog != null) cores.add(JAORefl.call(dialog, "getCoreUI"));
        cores.add(JAORefl.call(ui, "getCore"));
        for (Object c : cores) {
            if (!(c instanceof UIPanelAPI)) continue;
            Object tab = JAORefl.call(c, "getCurrentTab");
            UIPanelAPI found = find(tab instanceof UIPanelAPI ? (UIPanelAPI) tab : (UIPanelAPI) c, 0);
            if (found != null) return new UIPanelAPI[]{(UIPanelAPI) c, found};
        }
        return null;
    }

    /**
     * 0.5.141: saves the ship on the refit screen as it is shown, the way the game's own s-mod dialog does after it spends
     * story points (ModPickerDialogV3: saveCurrentVariant, syncWithCurrentVariant, setEditedSinceSave(false)). The refit
     * screen's Undo then goes back to this loadout. False when the refit panel wasn't found.
     */
    static boolean saveShown() {
        try {
            UIPanelAPI[] at = locate(Global.getSector().getCampaignUI());
            if (at == null || !JAORefl.ran(at[1], "saveCurrentVariant")) return false;
            JAORefl.call(at[1], "syncWithCurrentVariant");
            JAORefl.callBool(at[1], "setEditedSinceSave", false);
            return true;
        } catch (Throwable t) {
            LOG.warn(TAG + "the refit screen didn't save the ship", t);
            return false;
        }
    }

    static UIPanelAPI find(UIComponentAPI c, int depth) {
        if (c instanceof UIPanelAPI && JAORefl.isRefitPanel(c.getClass())) return (UIPanelAPI) c;
        if (depth >= 4) return null;
        for (Object o : JAORefl.children(c)) {
            if (!(o instanceof UIComponentAPI)) continue;
            UIPanelAPI f = find((UIComponentAPI) o, depth + 1);
            if (f != null) return f;
        }
        return null;
    }

    /** Every visible element under c with no children of its own; hidden ones (no opacity) and our buttons are skipped. */
    void collect(UIComponentAPI c, List<UIComponentAPI> leaves, int depth) {
        if (ours.contains(c)) return;
        if (depth > 0 && c.getOpacity() <= 0f) return;
        boolean any = false;
        if (depth <= 16) for (Object o : JAORefl.children(c)) if (o instanceof UIComponentAPI) { any = true; collect((UIComponentAPI) o, leaves, depth + 1); }
        if (!any) leaves.add(c);
    }

    /** Something on the refit screen: its rectangle, its name for the log, and soft when a grid cell may lie over it. */
    static final class El {
        final float[] r;
        final String name;
        final boolean soft;
        El(float[] r, String name, boolean soft) { this.r = r; this.name = name; this.soft = soft; }
    }

    /** Where each button goes (bottom-left corners by button id; a button with no room is missing), and the grid cells tried that were taken. */
    static final class Plan {
        final java.util.Map<String, float[]> at = new java.util.LinkedHashMap<>();
        final List<String> taken = new ArrayList<>();
    }

    /** The first line of the game's placement hint at the refit screen's bottom right (coreui.refit.o0OO); the second is the weapon's name. */
    static final String HINT = "Shift-click to place another";

    /**
     * What the leaves take up. Backgrounds and the ship display (over 15 percent of the panel) don't count, what's drawn
     * on them does. Soft: the ship display's own nameless buttons (0.5.124) and labels with no text.
     * 0.5.134: the placement hint is two labels of 300 x 15, right-aligned and empty until a weapon is picked. They span
     * the top two cells of the second button column, so Fleet analysis and Lock never went there. With text they count
     * as wide as the text.
     */
    static List<El> elements(List<UIComponentAPI> leaves, Object shipDisplay) {
        java.util.Set<Object> hints = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (UIComponentAPI c : leaves) if (c instanceof LabelAPI && HINT.equals(((LabelAPI) c).getText()) && parent(c) != null) hints.add(parent(c));
        List<El> out = new ArrayList<>();
        for (UIComponentAPI c : leaves) {
            float[] r = rect(c);
            if (r[2] < 2f || r[3] < 2f) continue;
            String t = c instanceof LabelAPI ? ((LabelAPI) c).getText() : text(c);
            boolean blank = t == null || t.trim().isEmpty();
            boolean soft = shipMarker(c, r) || (blank && (c instanceof LabelAPI || (c instanceof ButtonAPI && under(c, shipDisplay))));
            if (!blank && c instanceof LabelAPI && hints.contains(parent(c))) {
                float tw = Math.min(r[2], ((LabelAPI) c).computeTextWidth(t));
                r = new float[]{r[0] + r[2] - tw, r[1], tw, r[3]};
            }
            out.add(new El(r, c.getClass().getSimpleName() + (blank ? "" : " \"" + t.replace('\n', ' ') + "\"") + " " + box(r), soft));
        }
        return out;
    }

    /** c is inside panel (up the parents). */
    static boolean under(UIComponentAPI c, Object panel) {
        if (panel == null) return false;
        UIComponentAPI p = parent(c);
        for (int i = 0; p != null && i < 20; i++, p = parent(p)) if (p == panel) return true;
        return false;
    }

    private static boolean noApiParent;

    /**
     * 0.5.141: c's parent. UIComponentAPI.getParent() is missing in the 0.98a API (the buttons turned off there with a
     * NoSuchMethodError); the game's UI classes have a public getParent() of their own on both versions.
     */
    static UIComponentAPI parent(UIComponentAPI c) {
        if (c == null) return null;
        if (!noApiParent) {
            try { return c.getParent(); }
            catch (LinkageError e) { noApiParent = true; }
        }
        Object p = JAORefl.call(c, "getParent");
        return p instanceof UIComponentAPI ? (UIComponentAPI) p : null;
    }

    /**
     * The spots for the buttons, in order. First the free cells of the game's button grid (Weapon groups, Autofit / Undo,
     * Strip / Repair, Run simulation, Next w/ free OP, Change s-mods, 3 apart): the column right of Autofit, then the one
     * right of that. Soft elements don't block those. The buttons left over go together in one block: above the grid, left
     * of Autofit, by the OP readout, or along the panel's edges. Without room for the block, Fleet analysis is left out
     * first (the Optimize fleet panel links to it).
     */
    static Plan plan(float[] panel, List<El> els, float[] op, float[] autofit, float w, float h, List<String> ids, float sw, float sh) {
        Plan p = new Plan();
        float[] screen = sw > 0f ? new float[]{0f, 0f, sw, sh} : null;
        List<El> solid = new ArrayList<>();
        float big = 0.15f * panel[2] * panel[3];
        for (El e : els) if (e.r[2] * e.r[3] <= big) solid.add(e);
        List<String> left = new ArrayList<>(ids);
        float dx = w + 3f, dy = h + 3f;
        if (autofit != null) {
            float x1 = autofit[0] + autofit[2] + 3f, y0 = autofit[1];
            for (float[] c : new float[][]{{x1, y0}, {x1, y0 - dy}, {x1 + dx, y0}, {x1 + dx, y0 - dy}, {x1 + dx, y0 - 2f * dy}, {x1, y0 - 2f * dy}}) {
                if (left.isEmpty()) break;
                float[] r = {c[0], c[1], w, h};
                String by = !inside(r, panel) || (screen != null && !inside(r, screen)) ? "the screen's edge" : blocker(r, solid, false);
                if (by == null) {
                    p.at.put(left.remove(0), c);
                    solid.add(new El(r, "our own button", false));
                } else p.taken.add("(" + Math.round(c[0]) + ", " + Math.round(c[1]) + ") by " + by);
            }
        }
        while (!left.isEmpty()) {
            int n = left.size();
            for (float[] a : anchors(panel, op, autofit, w, h)) {
                for (int across = 0; across < (n > 1 ? 2 : 1); across++) {
                    float bw = across == 1 ? n * dx - 3f : w, bh = across == 1 ? h : n * dy - 3f;
                    // an anchor is the corner the block grows from: a[2], a[3] say which side of it the block lies on
                    float[] r = {a[2] > 0f ? a[0] : a[0] - bw, a[3] > 0f ? a[1] : a[1] - bh, bw, bh};
                    if (!inside(r, panel) || (screen != null && !inside(r, screen)) || blocker(r, solid, true) != null) continue;
                    for (int i = 0; i < n; i++) p.at.put(left.get(i), across == 1 ? new float[]{r[0] + i * dx, r[1]} : new float[]{r[0], r[1] + (n - 1 - i) * dy});
                    return p;
                }
            }
            if (!left.remove(ANALYSE)) left.remove(left.size() - 1);
        }
        return p;
    }

    /** Corners a block of buttons can grow from: x, y, then 1 or -1 for right or left of x and above or below y. */
    static List<float[]> anchors(float[] panel, float[] op, float[] autofit, float w, float h) {
        List<float[]> out = new ArrayList<>();
        if (autofit != null) {
            float x0 = autofit[0], dx = w + 3f, y = autofit[1] + autofit[3] + 3f;
            for (float up = 0f; up <= 120f; up += 6f) for (int col = 2; col >= 0; col--) out.add(new float[]{x0 + col * dx, y + up, 1f, 1f});
            out.add(new float[]{x0 - GAP, autofit[1] + autofit[3], -1f, -1f});
        }
        if (op != null) {
            out.add(new float[]{op[0] + op[2], op[1] - GAP, -1f, -1f});
            out.add(new float[]{op[0] - GAP, op[1] + op[3], -1f, -1f});
            out.add(new float[]{op[0] + op[2], op[1] + op[3] + GAP, -1f, 1f});
        }
        for (float x = panel[0] + panel[2] - 10f; x >= panel[0] + 10f + w; x -= Math.max(1f, w / 2f)) {
            out.add(new float[]{x, panel[1] + panel[3] - 6f, -1f, -1f});
            out.add(new float[]{x, panel[1] + 6f, -1f, 1f});
        }
        return out;
    }

    /** The first element within 2 units of r (its name), or null; soft ones only when asked for. */
    static String blocker(float[] r, List<El> els, boolean softToo) {
        for (El e : els) if ((softToo || !e.soft) && overlaps(r, e.r, 2f)) return e.name;
        return null;
    }

    /**
     * A marker on the ship display: a button with no text, square, 40 to 60 units a side (weapon slots and module
     * markers are 50). A capital's rear markers reach into the button grid (Vatican Mk.I, 12/10: two in the cell right of
     * Autofit, so Optimize fleet had no room).
     */
    static boolean shipMarker(UIComponentAPI c, float[] r) {
        if (!(c instanceof ButtonAPI)) return false;
        String t = text(c);
        if (t != null && !t.trim().isEmpty()) return false;
        return Math.abs(r[2] - r[3]) < 1f && r[2] >= 40f && r[2] <= 60f;
    }

    /** One button in its own panel. */
    CustomPanelAPI single(float w, float h, String id, String label) {
        CustomPanelAPI p = Global.getSettings().createCustom(w, h, new BaseCustomUIPanelPlugin() {
            @Override public void buttonPressed(Object pressedId) { pressed(pressedId); }
        });
        TooltipMakerAPI t = p.createUIElement(w, h, false);
        addButton(t, id, label, w, h, 0f);
        p.addUIElement(t).inTL(0f, 0f);
        return p;
    }

    void pressed(Object id) {
        // 0.5.141: an exception that leaves a button press closes the game
        try {
            if (OPEN.equals(id)) openOrder();
            else if (OPTIMIZE.equals(id)) openOptimize();
            else if (ANALYSE.equals(id)) openAnalysis();
            else if (LOCK.equals(id)) {
                Object m = refit == null ? null : JAORefl.call(refit, "getMember");
                if (m instanceof com.fs.starfarer.api.fleet.FleetMemberAPI) JAOLocks.toggle((com.fs.starfarer.api.fleet.FleetMemberAPI) m);
                refreshLock(true);
            }
        } catch (Throwable t) {
            LOG.warn(TAG + label(String.valueOf(id)) + " didn't open", t);
            try { closeOrder(); } catch (Throwable ignored) { }
        }
    }

    /** "Lock / Unlock this ship" with its label kept to the ship the refit screen shows. */
    CustomPanelAPI lockPanel(float w, float h) {
        CustomPanelAPI p = Global.getSettings().createCustom(w, h, new BaseCustomUIPanelPlugin() {
            @Override public void buttonPressed(Object pressedId) { pressed(pressedId); }
        });
        TooltipMakerAPI t = p.createUIElement(w, h, false);
        lockButton = addButton(t, LOCK, LOCK_LABEL, w, h, 0f);
        p.addUIElement(t).inTL(0f, 0f);
        lockShown = null;
        lockStateShown = null;
        return p;
    }

    /** Sets the lock button's label for the ship on the screen when the ship or its lock changed (or when forced). */
    void refreshLock(boolean force) {
        if (lockButton == null || refit == null) return;
        Object m = JAORefl.call(refit, "getMember");
        boolean locked = m instanceof com.fs.starfarer.api.fleet.FleetMemberAPI && JAOLocks.locked((com.fs.starfarer.api.fleet.FleetMemberAPI) m);
        if (!force && m == lockShown && lockStateShown != null && lockStateShown == locked) return;
        lockButton.setText(locked ? UNLOCK_LABEL : LOCK_LABEL);
        lockButton.setEnabled(m instanceof com.fs.starfarer.api.fleet.FleetMemberAPI);
        lockShown = m;
        lockStateShown = locked;
    }

    /** A button in the game's colors at y from the element's top, with its tooltip. */
    static ButtonAPI addButton(TooltipMakerAPI t, String id, String label, float w, float h, float y) {
        ButtonAPI b = t.addButton(label, id, Misc.getBasePlayerColor(), Misc.getDarkPlayerColor(), Alignment.MID, CutStyle.ALL, w, h, 0f);
        b.getPosition().inTL(0f, y);
        t.addTooltipToPrevious(new TooltipMakerAPI.TooltipCreator() {
            public boolean isTooltipExpandable(Object o) { return false; }
            public float getTooltipWidth(Object o) { return 440f; }
            public void createTooltip(TooltipMakerAPI tt, boolean expanded, Object o) {
                if (OPEN.equals(id)) {
                    tt.addPara("Plans the whole fleet's Optimal fits together like every weapon and fighter blueprint you know "
                            + "is in stock, then lists everything custom production would have to build for it. Nothing gets ordered "
                            + "until you hit Queue all, and if you hit it again later it only orders what's still missing.", 0f);
                    tt.addPara("Budget: %s of your credits (you can change that in the mod's settings).", 6f, Misc.getHighlightColor(),
                            Math.round(JAOSettings.productionBudget * 100f) + "%");
                } else if (OPTIMIZE.equals(id)) {
                    tt.addPara("This brings up the Optimize fleet settings first (storage, stored ships, shops and a credit limit, s-mods, "
                            + "officers and augments). Plan fleet then plans every combat ship's Optimal fit together, balancing the whole "
                            + "fleet (anti-shield, armor-cracking, fighter roles), and shows you what changes on each ship. Nothing actually "
                            + "changes until you hit Apply to all ships.", 0f);
                } else if (LOCK.equals(id)) {
                    tt.addPara("Locks or unlocks the ship shown here. Optimize fleet and Order fleet weapons leave a locked ship "
                            + "alone, so its weapons, wings, hullmods, vents and capacitors stay the same, nothing gets ordered for it, "
                            + "and what it carries doesn't get used on other ships. It still counts toward the fleet's balance though.", 0f);
                    tt.addPara("You can still use Optimal from the Autofit button on a locked ship if you want to.", 6f);
                } else {
                    tt.addPara("Shows you what your fleet's carrying (anti-shield and armor-cracking against what it should have, damage types, "
                            + "fighter roles, point defense, range bands and empty mounts) with some recommendations. It doesn't change anything, it's just a look.", 0f);
                }
            }
        }, TooltipMakerAPI.TooltipLocation.BELOW);
        return b;
    }

    /** Plans the order and shows it centred over the screen, in the core UI so it sits above the refit screen. */
    void openOrder() {
        if (overlay != null) return;
        JAOOrderPanel content = new JAOOrderPanel(JAOOrderPanel.start(), this::closeOrder, true);
        if (show(content, JAOOrderPanel.W, JAOOrderPanel.H)) content.build(overlay);
    }

    /** The fleet analysis, centred over the screen like the order; its Optimize fleet button opens that panel instead. */
    void openAnalysis() {
        if (overlay != null) return;
        JAOAnalysisPanel content = new JAOAnalysisPanel(JAOAnalysisPanel.analyseNow(), this::closeOrder, () -> { closeOrder(); openOptimize(); }, true);
        if (show(content, JAOAnalysisPanel.W, JAOAnalysisPanel.H)) content.build(overlay);
    }

    /** Optimize fleet: plans the whole fleet, then shows what would change, over the screen; it links to Fleet analysis. */
    void openOptimize() {
        if (overlay != null) return;
        JAOFleetPanel content = new JAOFleetPanel(() -> JAOFleetPanel.start(refit), refit, this::closeOrder, () -> { closeOrder(); openAnalysis(); }, true);
        if (show(content, JAOFleetPanel.W, JAOFleetPanel.H)) content.build(overlay);
    }

    private boolean show(JAOOverlayPanel content, float w, float h) {
        UIPanelAPI host = core != null ? core : refit;
        if (host == null) return false;
        overlay = Global.getSettings().createCustom(w, h, content);
        shown = content;
        PositionAPI hp = host.getPosition();
        float sw = screen(true) > 0f ? screen(true) : hp.getWidth(), sh = screen(false) > 0f ? screen(false) : hp.getHeight();
        host.addComponent(overlay).inBL((sw - w) / 2f - hp.getX(), (sh - h) / 2f - hp.getY());
        overlayHost = host;
        return true;
    }

    void closeOrder() {
        // 0.5.60: every way the panel closes stops its planning
        try { if (shown != null) shown.closing(); } catch (Throwable ignored) { }
        shown = null;
        try { if (overlay != null && overlayHost != null) overlayHost.removeComponent(overlay); } catch (Throwable ignored) { }
        overlay = null;
        overlayHost = null;
    }

    /** The panel on screen, for closing(). */
    private JAOOverlayPanel shown;

    void remove() {
        for (CustomPanelAPI b : ours) {
            try { if (refit != null) refit.removeComponent(b); } catch (Throwable ignored) { }
        }
        ours.clear();
        lockButton = null;
    }

    /** What was found while the button can't be placed, when it changes, a few times a session. */
    void report(String why, List<UIComponentAPI> leaves, float[] op, float[] autofit) {
        if (reports >= 6) return;
        String r = TAG + "not shown: " + why + (refit != null ? " in " + refit.getClass().getName() + " " + box(rect(refit)) : "")
                + "; OP readout " + box(op) + ", Autofit button " + box(autofit) + (leaves != null ? ", " + leaves.size() + " elements; buttons " + buttons(leaves) : "");
        if (r.equals(lastReport)) return;
        lastReport = r;
        reports++;
        LOG.info(r);
    }

    static String text(UIComponentAPI c) {
        if (!(c instanceof ButtonAPI)) return null;
        try { return ((ButtonAPI) c).getText(); } catch (Throwable t) { return null; }
    }

    static String buttons(List<UIComponentAPI> leaves) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (UIComponentAPI c : leaves) {
            if (!(c instanceof ButtonAPI) || shipMarker(c, rect(c))) continue;
            if (n++ >= 24) { b.append(" ..."); break; }
            String t = text(c);
            b.append(n > 1 ? ", " : "").append('"').append(t == null ? "" : t.replace('\n', ' ')).append("\" ").append(box(rect(c)));
        }
        return n == 0 ? "none" : b.toString();
    }

    static float screen(boolean width) {
        try { return width ? Global.getSettings().getScreenWidth() : Global.getSettings().getScreenHeight(); } catch (Throwable t) { return 0f; }
    }

    static float[] rectOf(Object o) { return o instanceof UIComponentAPI ? rect((UIComponentAPI) o) : null; }

    static float[] rect(UIComponentAPI c) {
        PositionAPI p = c.getPosition();
        return new float[]{p.getX(), p.getY(), p.getWidth(), p.getHeight()};
    }

    static boolean overlaps(float[] a, float[] b, float margin) {
        return a[0] < b[0] + b[2] + margin && b[0] < a[0] + a[2] + margin && a[1] < b[1] + b[3] + margin && b[1] < a[1] + a[3] + margin;
    }

    static boolean inside(float[] a, float[] outer) {
        return a[0] >= outer[0] && a[1] >= outer[1] && a[0] + a[2] <= outer[0] + outer[2] && a[1] + a[3] <= outer[1] + outer[3];
    }

    static String box(float[] r) {
        return r == null ? "none" : "(" + Math.round(r[0]) + ", " + Math.round(r[1]) + ", " + Math.round(r[2]) + "x" + Math.round(r[3]) + ")";
    }
}
