package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 0.5.133: the Autofit dialog's preview of an Optimal fit in frame steps.
 *
 * What the game allows (0.98.5a, com.fs.starfarer.coreui.refit.auto.E): the dialog's updatePreview() clones the ship's
 * loadout, calls AutofitPlugin.doFit(clone, goal, 0, previewDelegate) and shows the clone when the call returns, so a
 * preview call must hand back a loadout in the same call. The dialog also asks the plugin for getCreditCost() every
 * frame while it is open, and updatePreview() is public.
 *
 * So: a preview call starts the fit as a JAOCoop job on a copy of the loadout and returns with the loadout as it is.
 * getCreditCost() gives the job about FRAME_MS a frame. When the job ends, the dialog's updatePreview() is called; the
 * fit it asks for is the one the job just kept (JAOOptimizer's Memo), so that call returns at once with the result.
 * Confirm is not a preview call: a running job is finished first, then Confirm takes its kept fit. A preview call for
 * another goal, ship or set of boxes ends the running job. The preview delegate only edits the loadout it is given
 * (no UI calls), so the job can use it between frames.
 *
 * The fit runs in one step as before when: the call is not from updatePreview(), the dialog can't be found on screen,
 * or showing a finished fit failed once this session.
 */
final class JAOPreview {
    static final long FRAME_MS = 8L;
    /** A job with no step for this long was left behind by a closed dialog. */
    static final long STALE_MS = 2_000L;

    /** The screen side: the dialog, its redraw and the progress line. A seam for the offline checks. */
    interface Host {
        /** The Autofit dialog on screen, null when there is none. */
        Object dialog();
        /** Asks the dialog for its preview again. False when it can't be asked. */
        boolean redraw(Object dialog);
        /** Shows or updates the progress line; null takes it away. */
        void progress(Object dialog, String text);
    }

    static Host host = new GameHost();
    /** Off for the session once a finished fit could not be shown. */
    static boolean enabled = true;

    private static JAOPreview running;
    private static boolean delivering, delivered, notFoundLogged;

    final Object owner;
    final String sig;
    final JAOCoop.Job job;
    final Object dialog;
    final Thread thread = Thread.currentThread();
    final long started = System.currentTimeMillis();
    long lastStepEnd = System.nanoTime(), lastText, maxStepNanos;
    int steps;

    private JAOPreview(Object owner, String sig, JAOCoop.Job job, Object dialog) {
        this.owner = owner; this.sig = sig; this.job = job; this.dialog = dialog;
    }

    static boolean running() { return running != null; }

    /** For the checks: the state a new session starts with. */
    static void reset(Host h) {
        if (running != null) end(running);
        host = h == null ? new GameHost() : h;
        enabled = true;
        delivering = delivered = notFoundLogged = false;
    }

    /**
     * Called by doFit before an Optimal fit. True: the fit runs (or already runs) in frame steps and the loadout stays
     * as it is for this call. False: the caller fits now, in this call.
     * owner: the plugin. sig: everything the request is (ship, goal, boxes). fit: makes the job's task (called only
     * when a job starts).
     */
    static boolean take(Object owner, String sig, Supplier<Runnable> fit) {
        if (delivering) { delivered = true; return false; }
        JAOPreview r = running;
        if (r != null && Thread.currentThread() != r.thread) return false;
        boolean preview = enabled && fromPreview();
        if (!preview) {
            // Confirm, or any other caller: the running fit ends first, and its kept result is what this call takes
            if (r != null) finish(r);
            return false;
        }
        if (r != null) {
            boolean stale = (System.nanoTime() - r.lastStepEnd) / 1_000_000L > STALE_MS;
            if (!stale && r.owner == owner && r.sig.equals(sig)) return true;
            end(r);
        }
        Object dialog;
        try { dialog = host.dialog(); } catch (Throwable t) { dialog = null; }
        if (dialog == null) {
            if (!notFoundLogged) log().info("Auto Outfitting: the Autofit dialog wasn't found on screen; the preview fit runs in one step");
            notFoundLogged = true;
            return false;
        }
        Runnable task = fit.get();
        JAOPreview p = new JAOPreview(owner, sig, new JAOCoop.Job(task, "Auto Outfitting preview fit"), dialog);
        running = p;
        // the first slice right away: a fit kept from a moment ago ends inside it, and the caller then shows it at once
        if (p.step()) { running = null; return false; }
        p.show();
        return true;
    }

    /**
     * 0.5.141: doFit took a goal that is not the Optimal fit. A redraw being delivered counts as shown (the player picked
     * another goal while the fit ran); an Optimal preview job this plugin started ends.
     */
    static void otherGoal(Object owner) {
        if (delivering) { delivered = true; return; }
        JAOPreview r = running;
        if (r != null && r.owner == owner && Thread.currentThread() == r.thread) end(r);
    }

    /** 0.5.141: on game load. A job left by a closed dialog ends, and the progress line's label and panel are let go. */
    static void clear() {
        try {
            JAOPreview r = running;
            if (r != null) end(r);
            else progress(null, null);
        } catch (Throwable ignored) { }
        running = null;
        delivering = delivered = false;
    }

    /** Game thread, every frame while the dialog is open (it asks the plugin for its credit cost each frame). */
    static void tick(Object owner) {
        JAOPreview r = running;
        if (r == null || delivering || r.owner != owner || Thread.currentThread() != r.thread) return;
        // one slice a frame: the dialog asks more than once in some frames
        if (System.nanoTime() - r.lastStepEnd < 2_000_000L) return;
        if (!r.step()) { r.show(); return; }
        running = null;
        progress(r.dialog, null);
        Object now;
        try { now = host.dialog(); } catch (Throwable t) { now = null; }
        long ms = System.currentTimeMillis() - r.started;
        log().info("Auto Outfitting: preview fit in " + r.steps + " frame steps over " + ms + " ms, longest step " + r.maxStepNanos / 1_000_000L + " ms"
                + (r.job.error() != null ? " (ended early: " + r.job.error() + ")" : ""));
        // the dialog it was started for is gone: the fit stays kept for the next preview of the ship
        if (now != r.dialog) return;
        delivering = true;
        delivered = false;
        boolean ok = false;
        try { ok = host.redraw(r.dialog); }
        catch (Throwable t) { log().warn("Auto Outfitting: couldn't ask the Autofit dialog for its preview again", t); }
        finally { delivering = false; }
        if (!ok || !delivered) {
            enabled = false;
            log().warn("Auto Outfitting: the finished preview fit couldn't be shown; preview fits run in one step for this session");
        }
    }

    /** One slice. True once the job ended. */
    private boolean step() {
        long t0 = System.nanoTime();
        try { return job.step(FRAME_MS); }
        finally {
            lastStepEnd = System.nanoTime();
            maxStepNanos = Math.max(maxStepNanos, lastStepEnd - t0);
            steps++;
        }
    }

    private void show() {
        long now = System.currentTimeMillis();
        if (now - lastText < 250L) return;
        lastText = now;
        progress(dialog, text((now - started) / 1000L));
    }

    static String text(long seconds) { return "Working on the Optimal fit ... " + seconds + " s"; }

    private static void progress(Object dialog, String text) {
        try { host.progress(dialog, text); } catch (Throwable ignored) { }
    }

    /** Runs the job to its end in this call. */
    private static void finish(JAOPreview r) {
        running = null;
        long until = System.currentTimeMillis() + 120_000L;
        while (!r.job.step(1_000L)) if (System.currentTimeMillis() > until) { r.job.cancel(); break; }
        progress(r.dialog, null);
    }

    /** Stops the job. */
    private static void end(JAOPreview r) {
        running = null;
        try { r.job.cancel(); } catch (Throwable ignored) { }
        progress(r.dialog, null);
    }

    /** True when the caller of doFit is the dialog's updatePreview(). */
    static boolean fromPreview() {
        StackTraceElement[] st = new Throwable().getStackTrace();
        for (int i = 0; i < st.length && i < 8; i++) if ("updatePreview".equals(st[i].getMethodName())) return true;
        return false;
    }

    private static org.apache.log4j.Logger log() { return Global.getLogger(JAOPreview.class); }

    /** The game's screen, read through JAORefl the way JAOScreenButton reads the refit screen. */
    static final class GameHost implements Host {
        private LabelAPI label;
        private UIPanelAPI labelHost;

        @Override
        public Object dialog() {
            CampaignUIAPI ui = Global.getSector().getCampaignUI();
            List<Object> roots = new ArrayList<>();
            InteractionDialogAPI d = ui.getCurrentInteractionDialog();
            for (Object core : new Object[]{d == null ? null : JAORefl.call(d, "getCoreUI"), JAORefl.call(ui, "getCore")}) {
                if (core == null) continue;
                // where the refit screen puts the dialog (the game's getDialogParentForSubDialog), then the core itself
                Object parent = JAORefl.call(core, "getDialogParentForSubDialog");
                if (parent != null) roots.add(parent);
                roots.add(core);
            }
            int[] left = {800};
            for (Object r : roots) {
                Object f = find(r, 0, left);
                if (f != null) return f;
            }
            return null;
        }

        /** The dialog: a panel with public updatePreview() and showNextMember(). Newest children first. */
        static Object find(Object c, int depth, int[] left) {
            if (c == null || left[0]-- <= 0) return null;
            if (isDialog(c.getClass())) return c;
            if (depth >= 4) return null;
            List<?> kids = JAORefl.children(c);
            for (int i = kids.size() - 1; i >= 0; i--) {
                Object f = find(kids.get(i), depth + 1, left);
                if (f != null) return f;
            }
            return null;
        }

        static boolean isDialog(Class<?> c) {
            return JAORefl.method(c, "updatePreview") != JAORefl.NONE && JAORefl.method(c, "showNextMember") != JAORefl.NONE;
        }

        @Override
        public boolean redraw(Object dialog) {
            if (dialog == null || !isDialog(dialog.getClass())) return false;
            JAORefl.call(dialog, "updatePreview");
            return true;
        }

        @Override
        public void progress(Object dialog, String text) {
            if (text == null) {
                if (label != null && labelHost != null) labelHost.removeComponent((UIComponentAPI) label);
                label = null;
                labelHost = null;
                return;
            }
            if (label != null) { label.setText(text); return; }
            if (!(dialog instanceof UIPanelAPI)) return;
            UIPanelAPI panel = (UIPanelAPI) dialog;
            LabelAPI l = Global.getSettings().createLabel(text, Fonts.DEFAULT_SMALL);
            l.setColor(Misc.getHighlightColor());
            // above the dialog's top edge when the screen has the room, else inside its top-left corner
            PositionAPI dp = panel.getPosition();
            boolean above = dp.getY() + dp.getHeight() + 26f <= Global.getSettings().getScreenHeight();
            panel.addComponent((UIComponentAPI) l).setSize(l.computeTextWidth(text) + 80f, 18f).inTL(12f, above ? -22f : 6f);
            label = l;
            labelHost = panel;
        }
    }
}
