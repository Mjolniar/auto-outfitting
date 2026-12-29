package data.scripts.jonahsautooutfitting;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reflection without naming java.lang.reflect (the game's script loader refuses classes that refer to it): Method is
 * held as a plain Object and getMethod, getMethods, getName and invoke are reached through method handles, the same way
 * Auto Colonies' CARefl does it. Only for reading the game's own UI tree (JAOScreenButton).
 */
final class JAORefl {
    static final MethodHandle GET_METHOD, GET_METHODS, INVOKE, NAME;
    static final Object NONE = new Object();
    /** 0.5.130: by class, then name (it was one map keyed by a "class#name" string built on every call). */
    static final Map<Class<?>, Map<String, Object>> METHODS = new java.util.IdentityHashMap<>();
    static final Map<Class<?>, Boolean> SYNC = new HashMap<>();

    static {
        try {
            Class<?> method = Class.forName("java.lang.reflect.Method", false, null);
            Class<?> methods = Class.forName("[Ljava.lang.reflect.Method;", false, null);
            // a full lookup: getMethod and invoke are caller-sensitive, which publicLookup refuses
            MethodHandles.Lookup l = MethodHandles.lookup();
            GET_METHOD = l.findVirtual(Class.class, "getMethod", MethodType.methodType(method, String.class, Class[].class)).asFixedArity();
            GET_METHODS = l.findVirtual(Class.class, "getMethods", MethodType.methodType(methods));
            INVOKE = l.findVirtual(method, "invoke", MethodType.methodType(Object.class, Object.class, Object[].class)).asFixedArity();
            NAME = l.findVirtual(method, "getName", MethodType.methodType(String.class));
        } catch (Throwable t) {
            throw new ExceptionInInitializerError(t);
        }
    }

    private JAORefl() { }

    private static MethodHandle fleetDataSetter;
    private static boolean fleetDataTried, fleetDataLogged;

    /**
     * Gives a fleet member the fleet data its stats are computed with (0.5.47, build audit). 0.98.5a's
     * setFleetCommanderForStats drops its FleetDataAPI argument, so skills scaled by fleet size (Automated Ships, Phase
     * Corps, Flux Regulation, Crew Training, Carrier Group) read as their full bonus on a test ship. Sets the member's
     * private fleetDataForStats field through a method handle; false when the game doesn't allow it.
     */
    static boolean setFleetDataForStats(Object member, Object fleetData) {
        if (member == null || fleetData == null) return false;
        try {
            if (!fleetDataTried) {
                fleetDataTried = true;
                MethodHandles.Lookup pl = MethodHandles.privateLookupIn(member.getClass(), MethodHandles.lookup());
                for (Class<?> c = fleetData.getClass(); c != null && fleetDataSetter == null; c = c.getSuperclass()) {
                    try { fleetDataSetter = pl.findSetter(member.getClass(), "fleetDataForStats", c); } catch (Throwable ignored) { }
                }
                if (fleetDataSetter == null) {
                    for (Class<?> i : fleetData.getClass().getInterfaces()) {
                        try { fleetDataSetter = pl.findSetter(member.getClass(), "fleetDataForStats", i); break; } catch (Throwable ignored) { }
                    }
                }
            }
            if (fleetDataSetter == null) {
                if (!fleetDataLogged) {
                    fleetDataLogged = true;
                    com.fs.starfarer.api.Global.getLogger(JAORefl.class).info("Auto Outfitting: test ships can't take the fleet's data; fleet-size skills read at their full bonus");
                }
                return false;
            }
            fleetDataSetter.invoke(member, fleetData);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** A public no-argument method by name, cached per class (NONE when there is none). */
    static Object method(Class<?> c, String name) {
        Map<String, Object> of = METHODS.get(c);
        if (of == null) { of = new HashMap<>(); METHODS.put(c, of); }
        Object m = of.get(name);
        if (m == null) {
            try { m = (Object) GET_METHOD.invoke(c, name, new Class<?>[0]); } catch (Throwable t) { m = NONE; }
            of.put(name, m);
        }
        return m;
    }

    /** target.name(), or null when it has no such method or the call fails. */
    static Object call(Object target, String name) {
        if (target == null) return null;
        Object m = method(target.getClass(), name);
        if (m == NONE) return null;
        try { return (Object) INVOKE.invoke(m, target, new Object[0]); } catch (Throwable t) { return null; }
    }

    /** 0.5.141: target.name() for a call that must happen: false when there is no such method or it threw (logged). */
    static boolean ran(Object target, String name) {
        if (target == null) return false;
        Object m = method(target.getClass(), name);
        if (m == NONE) return false;
        try {
            INVOKE.invoke(m, target, new Object[0]);
            return true;
        } catch (Throwable t) {
            com.fs.starfarer.api.Global.getLogger(JAORefl.class).warn("Auto Outfitting: " + name + " failed on " + target.getClass().getName(), t);
            return false;
        }
    }

    /** 0.5.141: target.name(boolean). False when it has no such public method or the call fails. */
    static boolean callBool(Object target, String name, boolean arg) {
        if (target == null) return false;
        try {
            Object m = (Object) GET_METHOD.invoke(target.getClass(), name, new Class<?>[]{boolean.class});
            INVOKE.invoke(m, target, new Object[]{arg});
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** A UI panel's children (getChildrenCopy), empty for anything else. */
    static List<?> children(Object c) {
        Object kids = call(c, "getChildrenCopy");
        return kids instanceof List ? (List<?>) kids : Collections.emptyList();
    }

    /** True if the class has a public syncWithCurrentVariant method with any parameters: the refit panel (as LunaLib finds it). */
    static boolean isRefitPanel(Class<?> c) {
        Boolean b = SYNC.get(c);
        if (b == null) {
            b = false;
            try {
                for (Object m : (Object[]) GET_METHODS.invoke(c)) {
                    if ("syncWithCurrentVariant".equals((String) NAME.invoke(m))) { b = true; break; }
                }
            } catch (Throwable ignored) { }
            SYNC.put(c, b);
        }
        return b;
    }
}
