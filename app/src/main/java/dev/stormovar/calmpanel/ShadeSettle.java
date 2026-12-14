package dev.stormovar.calmpanel;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.lang.reflect.Constructor;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * The One UI update made the notification shade / quick panel overshoot when it
 * opens (the screen recording shows the tiles, brightness row and notification cards spreading
 * apart by up to ~30 px, staggered from top to bottom, then sliding back).
 *
 * The exact Samsung class isn't known yet (no decompile of the new System UI), so this covers every
 * way System UI can make something overshoot, each with its own switch:
 * <ul>
 * <li>springs: any spring whose damping ratio is below 1 (androidx / framework SpringForce, Compose
 *     spring specs, the mechanics library, Samsung's own spring classes found by name) is made
 *     critically damped, so it settles without passing its target.</li>
 * <li>curves: overshooting interpolators and easing curves are clamped at 1.</li>
 * <li>stretch: pull-down overscroll stretch (EdgeEffect, RenderNode stretch, AOSP over-expansion and
 *     notification overscroll) is switched off.</li>
 * </ul>
 * With debug on, the log names each spring/curve that was changed, and per-frame view offsets in
 * the shade window while it opens, so a later version can target just the right class.
 */
final class ShadeSettle {

    static volatile boolean springs = true, curves = true, stretch = true, debug;
    private static final Set<String> SEEN = new HashSet<>();
    private static int hooked;

    static void install(ClassLoader cl, String apkPath) {
        startConfigRefresher();
        try { hookFrameworkSprings(cl); } catch (Throwable t) { log("framework springs: " + t); }
        try { hookCurves(cl); } catch (Throwable t) { log("curves: " + t); }
        try { hookStretch(cl); } catch (Throwable t) { log("stretch: " + t); }
        try { scanApp(cl, apkPath); } catch (Throwable t) { log("class scan: " + t); }
        XposedBridge.log(MainHook.TAG + "" + hooked + " hooks installed");
    }

    // ---- settings ------------------------------------------------------------------------------

    static volatile long loadedAt = System.currentTimeMillis();

    private static void startConfigRefresher() {
        Thread t = new Thread(() -> {
            int n = 0;
            while (true) {
                try {
                    if (Bridge.context != null) {
                        android.os.Bundle c = Bridge.config();
                        boolean on = Bridge.on(c, "enabled");
                        springs = on && Bridge.on(c, "springs");
                        curves = on && Bridge.on(c, "curves");
                        stretch = on && Bridge.on(c, "stretch");
                        debug = Bridge.on(c, "debug");
                        if (c != null) {
                            ShadeStyle.style = Math.max(0, Math.min(StyleAnim.NAMES.length - 1, c.getInt("style", 0)));
                            ShadeStyle.speed = StyleAnim.clampSpeed(c.getInt("speed", 1));
                        }
                        if (n++ % 2 == 0) sendStatus();
                    }
                    Thread.sleep(4000);
                } catch (Throwable ignored) {
                    try { Thread.sleep(4000); } catch (InterruptedException e) { return; }
                }
            }
        }, "CalmShadeConfig");
        t.setDaemon(true);
        t.start();
    }

    private static void sendStatus() {
        android.os.Bundle st = new android.os.Bundle();
        st.putString("version", MainHook.VERSION);
        st.putString("loadedAt", String.valueOf(loadedAt));
        st.putString("sentAt", String.valueOf(System.currentTimeMillis()));
        st.putString("hooks", String.valueOf(hooked));
        st.putString("source", Bridge.source);
        st.putString("error", Bridge.lastError);
        st.putString("style", StyleAnim.NAMES[ShadeStyle.style]);
        st.putString("calm", springs + "/" + curves + "/" + stretch);
        ShadeStyle.putStatus(st);
        Bridge.status(st);
    }

    private static void log(String s) {
        XposedBridge.log(MainHook.TAG + "calm: " + s);
    }

    /** Debug log, once per distinct key. */
    private static void once(String key, String s) {
        if (!debug) return;
        synchronized (SEEN) {
            if (SEEN.size() > 400 || !SEEN.add(key)) return;
        }
        Bridge.log("calm: " + s);
    }

    private static String caller() {
        StackTraceElement[] st = new Throwable().getStackTrace();
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (StackTraceElement e : st) {
            String c = e.getClassName();
            if (c.startsWith("dev.stormovar") || c.startsWith("de.robv") || c.startsWith("java.") || c.startsWith("LSP")
                    || c.contains("lsposed") || c.contains("xposed") || c.startsWith("org.lsposed") || c.startsWith("android.os")
                    || c.startsWith("J.") || c.contains("vector") && c.contains("hook")) continue;
            if (sb.length() > 0) sb.append(" < ");
            sb.append(c.substring(c.lastIndexOf('.') + 1)).append('.').append(e.getMethodName());
            if (++n == 4) break;
        }
        return sb.toString();
    }

    // ---- springs -------------------------------------------------------------------------------

    private static final XC_MethodHook DAMPING_SETTER = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam p) {
            if (!springs || p.args.length != 1) return;
            Object a = p.args[0];
            if (a instanceof Float && (Float) a < 1f && (Float) a > 0f) {
                once("set " + p.method.getDeclaringClass().getName() + caller(), "spring " + p.method.getDeclaringClass().getSimpleName()
                        + " damping " + a + " -> 1 from " + caller());
                p.args[0] = 1f;
            } else if (a instanceof Double && (Double) a < 1d && (Double) a > 0d) {
                p.args[0] = 1d;
            }
        }
    };

    /** SpringForce() starts at damping 0.5 without calling the setter: fix it right after. */
    private static XC_MethodHook springForceCtor(final String field) {
        return new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                if (!springs) return;
                try {
                    double d = XposedHelpers.getDoubleField(p.thisObject, field);
                    if (d < 1d) XposedHelpers.setDoubleField(p.thisObject, field, 1d);
                } catch (Throwable ignored) {
                }
            }
        };
    }

    private static void hookFrameworkSprings(ClassLoader cl) {
        String[] forces = {"androidx.dynamicanimation.animation.SpringForce",
                "com.android.internal.dynamicanimation.animation.SpringForce"};
        for (String n : forces) {
            Class<?> c = XposedHelpers.findClassIfExists(n, cl);
            if (c == null) continue;
            XposedBridge.hookAllMethods(c, "setDampingRatio", DAMPING_SETTER);
            XposedBridge.hookAllConstructors(c, springForceCtor("mDampingRatio"));
            hooked += 2;
        }
        // Compose
        Class<?> sim = XposedHelpers.findClassIfExists("androidx.compose.animation.core.SpringSimulation", cl);
        if (sim != null) {
            XposedBridge.hookAllMethods(sim, "setDampingRatio", DAMPING_SETTER);
            hooked++;
        }
        String[] specs = {"androidx.compose.animation.core.SpringSpec", "androidx.compose.animation.core.FloatSpringSpec",
                "androidx.compose.animation.core.VectorizedSpringSpec"};
        for (String n : specs) {
            Class<?> c = XposedHelpers.findClassIfExists(n, cl);
            if (c == null) continue;
            hookSpringArgs(c);
        }
    }

    /**
     * Calls into spring-named classes that pass (damping, stiffness) or (stiffness, damping) as floats:
     * a value in [0.05, 1) next to a float >= 5 is taken as the damping ratio and raised to 1.
     */
    private static final XC_MethodHook SPRING_ARGS = new XC_MethodHook() {
        @Override
        protected void beforeHookedMethod(MethodHookParam p) {
            if (!springs) return;
            Object[] a = p.args;
            int best = -1;
            float bestV = 0f;
            for (int i = 0; i < a.length; i++) {
                if (!(a[i] instanceof Float)) continue;
                float v = (Float) a[i];
                if (v < 0.05f || v >= 1f) continue;
                boolean nextToStiffness = (i > 0 && a[i - 1] instanceof Float && (Float) a[i - 1] >= 5f)
                        || (i + 1 < a.length && a[i + 1] instanceof Float && (Float) a[i + 1] >= 5f);
                if (nextToStiffness && v > bestV) {
                    best = i;
                    bestV = v;
                }
            }
            if (best < 0) return;
            String cls = p.method.getDeclaringClass().getName();
            once("args " + cls + "#" + p.method.getName() + caller(), "spring " + cls.substring(cls.lastIndexOf('.') + 1)
                    + "." + (p.method instanceof Constructor ? "<init>" : p.method.getName()) + " damping " + bestV + " -> 1 from " + caller());
            a[best] = 1f;
        }
    };

    private static boolean hasTwoFloats(Class<?>[] ps) {
        int n = 0;
        for (Class<?> t : ps) if (t == float.class) n++;
        return n >= 2;
    }

    private static void hookSpringArgs(Class<?> c) {
        for (Constructor<?> k : c.getDeclaredConstructors()) {
            if (hasTwoFloats(k.getParameterTypes())) {
                XposedBridge.hookMethod(k, SPRING_ARGS);
                hooked++;
            }
        }
        for (Method m : c.getDeclaredMethods()) {
            if (Modifier.isAbstract(m.getModifiers())) continue;
            String n = m.getName().toLowerCase(Locale.US);
            if (n.contains("damp") && m.getParameterTypes().length == 1
                    && (m.getParameterTypes()[0] == float.class || m.getParameterTypes()[0] == double.class)) {
                XposedBridge.hookMethod(m, DAMPING_SETTER);
                hooked++;
                continue;
            }
            boolean factory = n.startsWith("copy") || n.startsWith("create") || n.startsWith("spring") || n.startsWith("of")
                    || n.startsWith("with") || n.startsWith("constructor") || n.startsWith("box") || n.equals("invoke")
                    || n.startsWith("set") || n.startsWith("get-") || n.contains("spring");
            if (factory && hasTwoFloats(m.getParameterTypes())) {
                XposedBridge.hookMethod(m, SPRING_ARGS);
                hooked++;
            }
        }
    }

    // ---- curves --------------------------------------------------------------------------------

    private static final XC_MethodHook CLAMP = new XC_MethodHook() {
        @Override
        protected void afterHookedMethod(MethodHookParam p) {
            if (!curves) return;
            Object r = p.getResult();
            if (r instanceof Float && (Float) r > 1f) {
                once("curve " + p.thisObject.getClass().getName() + caller(), "curve " + p.thisObject.getClass().getSimpleName()
                        + " overshoot clamped (" + r + ") from " + caller());
                p.setResult(1f);
            }
        }
    };

    private static void hookCurves(ClassLoader cl) {
        String[] names = {"android.view.animation.OvershootInterpolator",
                "android.view.animation.AnticipateOvershootInterpolator",
                "android.view.animation.PathInterpolator",
                "androidx.core.view.animation.PathInterpolatorCompat",
                "androidx.compose.animation.core.CubicBezierEasing"};
        for (String n : names) {
            Class<?> c = XposedHelpers.findClassIfExists(n, cl);
            if (c == null) continue;
            for (Method m : c.getDeclaredMethods()) {
                if ((m.getName().equals("getInterpolation") || m.getName().equals("transform"))
                        && m.getReturnType() == float.class && m.getParameterTypes().length == 1) {
                    XposedBridge.hookMethod(m, CLAMP);
                    hooked++;
                }
            }
        }
    }

    // ---- stretch / overscroll ------------------------------------------------------------------

    private static void hookStretch(ClassLoader cl) {
        // Android 12+ stretch overscroll.
        Class<?> ee = android.widget.EdgeEffect.class;
        XC_MethodHook zero = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!stretch) return;
                once("edge " + caller(), "overscroll stretch removed from " + caller());
                Class<?> rt = ((Method) p.method).getReturnType();
                p.setResult(rt == float.class ? 0f : rt == boolean.class ? (Object) false : null);
            }
        };
        for (String m : new String[]{"onPull", "onPullDistance", "onAbsorb"}) {
            XposedBridge.hookAllMethods(ee, m, zero);
            hooked++;
        }
        XposedBridge.hookAllMethods(ee, "getDistance", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (stretch) p.setResult(0f);
            }
        });
        try {
            XposedBridge.hookAllMethods(android.graphics.RenderNode.class, "stretch", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    if (!stretch) return;
                    once("rn " + caller(), "RenderNode stretch removed from " + caller());
                    p.setResult(((Method) p.method).getReturnType() == boolean.class ? (Object) false : null);
                }
            });
            hooked++;
        } catch (Throwable t) {
            log("RenderNode.stretch: " + t);
        }

        // AOSP shade over-expansion / notification overscroll: pull the amounts to 0.
        String[][] targets = {
                {"com.android.systemui.shade.NotificationPanelViewController", "setOverExpansion"},
                {"com.android.systemui.shade.QuickSettingsControllerImpl", "setOverScrollAmount"},
                {"com.android.systemui.shade.QuickSettingsController", "setOverScrollAmount"},
                {"com.android.systemui.qs.QSImpl", "setOverScrollAmount"},
                {"com.android.systemui.qs.QSFragmentLegacy", "setOverScrollAmount"},
                {"com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout", "setOverScrollAmount"},
                {"com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout", "setOverExpansion"},
                {"com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout", "setOverScrolledPixels"},
                {"com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutController", "setOverExpansion"},
                {"com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayoutController", "setOverScrollAmount"},
                {"com.android.systemui.statusbar.notification.stack.AmbientState", "setOverExpansion"},
                {"com.android.systemui.statusbar.notification.stack.AmbientState", "setOverScrollAmount"},
        };
        XC_MethodHook zeroFloat = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                if (!stretch) return;
                for (int i = 0; i < p.args.length; i++) {
                    if (p.args[i] instanceof Float && (Float) p.args[i] != 0f) {
                        once("ov " + p.method.getDeclaringClass().getName() + p.method.getName(), "over-expansion "
                                + p.method.getDeclaringClass().getSimpleName() + "." + p.method.getName() + "(" + p.args[i] + ") -> 0");
                        p.args[i] = 0f;
                        return;
                    }
                }
            }
        };
        List<String> found = new ArrayList<>();
        for (String[] t : targets) {
            Class<?> c = XposedHelpers.findClassIfExists(t[0], cl);
            if (c == null) continue;
            int n = XposedBridge.hookAllMethods(c, t[1], zeroFloat).size();
            if (n > 0) {
                hooked += n;
                found.add(c.getSimpleName() + "." + t[1]);
            }
        }
        log("over-expansion hooks: " + found);
    }

    // ---- Samsung / library classes found by name -------------------------------------------------

    @SuppressWarnings("deprecation")
    private static void scanApp(ClassLoader cl, String apkPath) throws java.io.IOException {
        if (apkPath == null) return;
        dalvik.system.DexFile dex = new dalvik.system.DexFile(apkPath);
        List<String> springCls = new ArrayList<>(), curveCls = new ArrayList<>();
        try {
            for (Enumeration<String> e = dex.entries(); e.hasMoreElements(); ) {
                String n = e.nextElement();
                String simple = n.substring(n.lastIndexOf('.') + 1);
                String low = simple.toLowerCase(Locale.US);
                if (n.startsWith("dev.stormovar") || n.startsWith("kotlin.")) continue;
                if (low.contains("spring") || (n.contains("mechanics") && low.contains("motion"))) springCls.add(n);
                else if ((low.contains("interpolator") || low.contains("easing")) && !n.startsWith("androidx.compose.ui")) curveCls.add(n);
            }
        } finally {
            try { dex.close(); } catch (Throwable ignored) { }
        }
        int s = 0, c = 0;
        for (String n : springCls) {
            try {
                Class<?> k = Class.forName(n, false, cl);
                if (k.isInterface()) continue;
                int before = hooked;
                hookSpringArgs(k);
                if (hooked > before) s++;
            } catch (Throwable ignored) {
            }
        }
        for (String n : curveCls) {
            try {
                Class<?> k = Class.forName(n, false, cl);
                if (k.isInterface() || Modifier.isAbstract(k.getModifiers())) continue;
                for (Method m : k.getDeclaredMethods()) {
                    if ((m.getName().equals("getInterpolation") || m.getName().equals("transform"))
                            && m.getReturnType() == float.class && m.getParameterTypes().length == 1
                            && m.getParameterTypes()[0] == float.class && !Modifier.isAbstract(m.getModifiers())) {
                        XposedBridge.hookMethod(m, CLAMP);
                        hooked++;
                        c++;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        log("app scan: " + springCls.size() + " spring classes (" + s + " hooked), " + curveCls.size()
                + " curve classes (" + c + " methods hooked)");
        springNames = springCls;
    }

    private static List<String> springNames = new ArrayList<>();

    // ---- debug: what moves in the shade while it opens ------------------------------------------

    static void watchWindow(final View root, String title) {
        if (title == null || !title.toLowerCase(Locale.US).contains("notificationshade")) return;
        final Map<View, float[]> last = new IdentityHashMap<>();
        final long[] state = {0, 0}; // [shown-at, lines]
        final boolean[] listed = {false};
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            boolean wasShown;

            @Override
            public boolean onPreDraw() {
                try {
                    if (!debug) return true;
                    if (!listed[0]) {
                        listed[0] = true;
                        Bridge.log("calm: spring-like classes in System UI: " + springNames);
                    }
                    boolean shown = root.isShown() && root.getHeight() > 0;
                    long now = android.os.SystemClock.uptimeMillis();
                    if (shown && !wasShown) {
                        state[0] = now;
                        state[1] = 0;
                        last.clear();
                    }
                    wasShown = shown;
                    if (!shown || now - state[0] > 2500 || state[1] > 300) return true;
                    StringBuilder sb = new StringBuilder();
                    sample(root, 0, sb, last, root.getHeight() / 12);
                    if (sb.length() > 0) {
                        state[1]++;
                        Bridge.log("calm frame +" + (now - state[0]) + "ms:" + sb);
                    }
                } catch (Throwable ignored) {
                }
                return true;
            }
        });
    }

    private static void sample(View v, int depth, StringBuilder sb, Map<View, float[]> last, int minH) {
        if (depth > 14 || v.getVisibility() != View.VISIBLE || v.getHeight() < minH) return;
        float ty = v.getTranslationY(), sy = v.getScaleY();
        float[] prev = last.get(v);
        if (prev == null || Math.abs(prev[0] - ty) >= 1f || Math.abs(prev[1] - sy) >= 0.002f) {
            if (prev != null || ty != 0f || sy != 1f) {
                String id = "";
                try {
                    if (v.getId() != View.NO_ID) id = "#" + v.getResources().getResourceEntryName(v.getId());
                } catch (Throwable ignored) {
                }
                sb.append(" | ").append(v.getClass().getSimpleName()).append(id)
                        .append(" ty=").append(Math.round(ty));
                if (sy != 1f) sb.append(" sy=").append(String.format(Locale.US, "%.3f", sy));
            }
            last.put(v, new float[]{ty, sy});
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) sample(g.getChildAt(i), depth + 1, sb, last, minH);
        }
    }
}
