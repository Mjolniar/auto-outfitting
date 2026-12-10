package data.scripts.jonahsautooutfitting;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.fleet.FleetMemberAPI;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Starship Legends' trait suggestions (0.5.122, user 12/09: "add support for trait suggestions, if one is being offered
 * for a ship at the time, select the one that is better for the ship, either leaving the one current or taking the one
 * offered"). Read from Starship Legends 2.7.2's jar.
 *  - A suggestion is an intel item (starship_legends.events.RepSuggestionPopupEvent) holding a bar event with the ship,
 *    one of its traits and a replacement of the same sign (bonus for bonus, malus for malus). Approving swaps them in
 *    place and costs nothing; the item lasts 120 days.
 *  - Reached through method handles (no compile-time link; the script loader refuses java.lang.reflect). The event's
 *    fields are package-private, so they are read through private lookups. Feature-detected: when a name doesn't
 *    resolve, present() is false and Optimize fleet leaves suggestions alone.
 *  - Answering presses the item's own buttons (buttonPressConfirmed with its BUTTON_ACCEPT / BUTTON_DISMISS and an intel
 *    screen that does nothing), so whatever the buttons do is what happens.
 */
final class JAOLegends {
    static final String MOD = "sun_starship_legends";
    private static final String PKG = "starship_legends.";
    private static boolean tried, ok;
    private static Class<?> intelClass;
    private static MethodHandle barEvent, evShip, evRep, evTrait, evOffered, evCrew, evBio, buttonAccept, buttonDismiss,
            trTypeId, trSign, trName, trTags, trRelevant, trType, ttBase, ttTrait, repGet, repTraits, repEffect, repHas;

    private JAOLegends() { }

    /** One open suggestion on a ship. */
    static final class Offer {
        IntelInfoPlugin intel;
        FleetMemberAPI ship;
        /** The record the suggestion changes, and the one the ship's stats are read from (the same object in a normal save). */
        Object rep, live;
        /** starship_legends.Trait: the ship's trait and the one offered for its place. */
        Object current, offered;
        String currentId = "", offeredId = "", currentName = "", offeredName = "";
        Set<String> currentTags = Collections.emptySet(), offeredTags = Collections.emptySet();
        /** +1 for a bonus pair, -1 for a malus pair. */
        int sign = 1;
        /** The current trait's effect over its type's base bonus (tier and loyalty), 1 when it can't be read. */
        float factor = 1f;
        boolean currentRelevant = true, offeredRelevant = true;
    }

    /** Resolves every name against this loader; false when one is missing. */
    static boolean resolve(ClassLoader cl) {
        try {
            intelClass = Class.forName(PKG + "events.RepSuggestionPopupEvent", false, cl);
            Class<?> own = Class.forName(PKG + "events.OwnCrewBarEvent", false, cl);
            Class<?> base = Class.forName(PKG + "events.BaseShipBarEvent", false, cl);
            Class<?> trait = Class.forName(PKG + "Trait", false, cl);
            Class<?> type = Class.forName(PKG + "TraitType", false, cl);
            Class<?> rep = Class.forName(PKG + "RepRecord", false, cl);
            MethodHandles.Lookup me = MethodHandles.lookup(), pub = MethodHandles.publicLookup();
            barEvent = MethodHandles.privateLookupIn(intelClass, me).findGetter(intelClass, "barEvent", own);
            MethodHandles.Lookup po = MethodHandles.privateLookupIn(own, me), pb = MethodHandles.privateLookupIn(base, me);
            evTrait = po.findGetter(own, "trait", trait);
            evOffered = po.findGetter(own, "replacementTrait", trait);
            evShip = pb.findGetter(base, "ship", FleetMemberAPI.class);
            evRep = pb.findGetter(base, "rep", rep);
            evCrew = pb.findGetter(base, "requiresCrew", boolean.class);
            evBio = pb.findGetter(base, "biological", boolean.class);
            buttonAccept = pub.findStaticGetter(intelClass, "BUTTON_ACCEPT", String.class);
            buttonDismiss = pub.findStaticGetter(intelClass, "BUTTON_DISMISS", String.class);
            trTypeId = pub.findVirtual(trait, "getTypeId", MethodType.methodType(String.class));
            trSign = pub.findVirtual(trait, "getEffectSign", MethodType.methodType(int.class));
            trName = pub.findVirtual(trait, "getName", MethodType.methodType(String.class, boolean.class, boolean.class));
            trTags = pub.findVirtual(trait, "getTags", MethodType.methodType(Set.class));
            trRelevant = pub.findVirtual(trait, "isRelevantFor", MethodType.methodType(boolean.class, FleetMemberAPI.class));
            trType = pub.findVirtual(trait, "getType", MethodType.methodType(type));
            ttBase = pub.findVirtual(type, "getBaseBonus", MethodType.methodType(float.class));
            ttTrait = pub.findVirtual(type, "getTrait", MethodType.methodType(trait, boolean.class));
            repGet = pub.findStatic(rep, "get", MethodType.methodType(rep, FleetMemberAPI.class));
            repTraits = pub.findVirtual(rep, "getTraits", MethodType.methodType(List.class));
            repEffect = pub.findVirtual(rep, "getTraitEffect", MethodType.methodType(float.class, trait));
            repHas = pub.findVirtual(rep, "hasTrait", MethodType.methodType(boolean.class, trait));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Starship Legends is enabled and its suggestion classes read as expected. */
    static boolean present() {
        if (!tried) {
            tried = true;
            try {
                if (Global.getSettings().getModManager().isModEnabled(MOD)) {
                    ok = resolve(Global.getSettings().getScriptClassLoader());
                    if (!ok) Global.getLogger(JAOLegends.class).info("Auto Outfitting: Starship Legends' trait suggestions don't read as expected; Optimize fleet leaves them alone");
                }
            } catch (Throwable t) { ok = false; }
        }
        return ok;
    }

    /** The open suggestions whose swap can still be made (the ship has the trait and not the replacement). */
    static List<Offer> offers() {
        List<Offer> out = new ArrayList<>();
        if (!present()) return out;
        try {
            for (IntelInfoPlugin i : Global.getSector().getIntelManager().getIntel(intelClass)) {
                try {
                    if (i == null || i.isEnding() || i.isEnded()) continue;
                    Object ev = (Object) barEvent.invoke(i);
                    if (ev == null) continue;
                    Offer o = new Offer();
                    o.intel = i;
                    o.ship = (FleetMemberAPI) evShip.invoke(ev);
                    o.rep = (Object) evRep.invoke(ev);
                    o.current = (Object) evTrait.invoke(ev);
                    o.offered = (Object) evOffered.invoke(ev);
                    if (o.ship == null || o.rep == null || o.current == null || o.offered == null || !open(o)) continue;
                    Object live = (Object) repGet.invoke(o.ship);
                    o.live = live == null ? o.rep : live;
                    boolean crew = (boolean) evCrew.invoke(ev), bio = (boolean) evBio.invoke(ev);
                    o.currentId = id(o.current);
                    o.offeredId = id(o.offered);
                    o.currentName = name(o.current, crew, bio, o.currentId);
                    o.offeredName = name(o.offered, crew, bio, o.offeredId);
                    o.currentTags = tags(o.current);
                    o.offeredTags = tags(o.offered);
                    o.sign = (int) trSign.invoke(o.current) < 0 ? -1 : 1;
                    o.currentRelevant = (boolean) trRelevant.invoke(o.current, o.ship);
                    o.offeredRelevant = (boolean) trRelevant.invoke(o.offered, o.ship);
                    float base = Math.abs((float) ttBase.invoke((Object) trType.invoke(o.current)));
                    float effect = Math.abs((float) repEffect.invoke(o.rep, o.current));
                    if (base > 1e-4f && effect > 1e-4f) o.factor = Math.max(0.5f, Math.min(20f, effect / base));
                    out.add(o);
                } catch (Throwable t) {
                    Global.getLogger(JAOLegends.class).warn("Auto Outfitting: couldn't read a Starship Legends trait suggestion", t);
                }
            }
        } catch (Throwable t) {
            Global.getLogger(JAOLegends.class).warn("Auto Outfitting: couldn't list Starship Legends' trait suggestions", t);
        }
        return out;
    }

    private static String id(Object trait) throws Throwable {
        String s = (String) trTypeId.invoke(trait);
        return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT);
    }

    private static String name(Object trait, boolean crew, boolean bio, String fallback) {
        try {
            String s = (String) trName.invoke(trait, crew, bio);
            return s == null || s.isEmpty() ? fallback : s;
        } catch (Throwable t) { return fallback; }
    }

    private static Set<String> tags(Object trait) {
        Set<String> out = new HashSet<>();
        try {
            Set<?> s = (Set<?>) trTags.invoke(trait);
            if (s != null) for (Object x : s) if (x != null) out.add(x.toString().toLowerCase(java.util.Locale.ROOT));
        } catch (Throwable ignored) { }
        return out;
    }

    /** The suggestion is still open: not ended, the ship has the trait and not the replacement. */
    static boolean open(Offer o) {
        try {
            if (o.intel.isEnding() || o.intel.isEnded()) return false;
            return (boolean) repHas.invoke(o.rep, o.current) && !(boolean) repHas.invoke(o.rep, o.offered);
        } catch (Throwable t) { return false; }
    }

    /** The same trait type with the other sign (null when the type has none: Ample Cargo Holds has no malus). */
    static Object twin(Object trait) {
        try {
            boolean bonus = (int) trSign.invoke(trait) >= 0;
            // TraitType.getTrait(true) is the malus
            return (Object) ttTrait.invoke((Object) trType.invoke(trait), bonus);
        } catch (Throwable t) { return null; }
    }

    /**
     * body's result with the ship's current trait replaced by t in its place (same trait count, same tier); the list
     * is put back before this returns. NaN when the swap can't be made. t == o.current: the ship as it is.
     */
    @SuppressWarnings("unchecked")
    static float with(Offer o, Object t, Supplier<Float> body) {
        if (t == null) return Float.NaN;
        try {
            if (t == o.current) return body.get();
            List<Object> traits = (List<Object>) (List<?>) repTraits.invoke(o.live);
            int i = traits.indexOf(o.current);
            if (i < 0) return Float.NaN;
            traits.set(i, t);
            try { return body.get(); }
            finally { traits.set(i, o.current); }
        } catch (Throwable e) {
            return Float.NaN;
        }
    }

    /** Presses "Approve the suggestion"; true when the ship now has the offered trait. */
    static boolean accept(Offer o) {
        try {
            o.intel.buttonPressConfirmed((Object) (String) buttonAccept.invoke(), new JAOStubIntelUi());
            return (boolean) repHas.invoke(o.rep, o.offered) && !(boolean) repHas.invoke(o.rep, o.current);
        } catch (Throwable t) {
            Global.getLogger(JAOLegends.class).warn("Auto Outfitting: couldn't approve a Starship Legends trait suggestion", t);
            return false;
        }
    }

    /** Presses "Disregard"; true when the item is on its way out. */
    static boolean dismiss(Offer o) {
        try {
            o.intel.buttonPressConfirmed((Object) (String) buttonDismiss.invoke(), new JAOStubIntelUi());
            return o.intel.isEnding() || o.intel.isEnded();
        } catch (Throwable t) {
            Global.getLogger(JAOLegends.class).warn("Auto Outfitting: couldn't dismiss a Starship Legends trait suggestion", t);
            return false;
        }
    }
}
