package dev.stormovar.calmpanel;

import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Plays the chosen pull-down style each time the shade window appears (the user starts pulling it
 * down). The shade's content is split into rows: the largest views that are no taller than a quarter
 * of the window and at least a fifth of its width (header, tile rows, brightness, buttons,
 * notification cards). Rows animate top to bottom with {@link StyleAnim}.
 */
final class ShadeStyle {

    static volatile int style = StyleAnim.NONE, speed = 1;
    /** Set when System UI reports the panel starting to expand from fully closed. */
    private static volatile long kickAt;
    private static float lastFraction;

    /** AOSP-style expansion callbacks, when this System UI still has them (a second way to see "opening"). */
    static void hookExpansion(ClassLoader cl) {
        String[][] targets = {
                {"com.android.systemui.shade.ShadeExpansionStateManager", "onPanelExpansionChanged"},
                {"com.android.systemui.shade.NotificationPanelViewController", "setExpandedFraction"},
        };
        for (String[] t : targets) {
            Class<?> c = de.robv.android.xposed.XposedHelpers.findClassIfExists(t[0], cl);
            if (c == null) continue;
            int n = de.robv.android.xposed.XposedBridge.hookAllMethods(c, t[1], new de.robv.android.xposed.XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    for (Object a : p.args) {
                        if (a instanceof Float) {
                            float f = (Float) a;
                            if (lastFraction <= 0f && f > 0f) {
                                kickAt = SystemClock.uptimeMillis();
                                kicks++;
                            }
                            lastFraction = f;
                            return;
                        }
                    }
                }
            }).size();
            de.robv.android.xposed.XposedBridge.log(MainHook.TAG + "style: expansion hook " + c.getSimpleName() + "." + t[1] + " x" + n);
            if (n > 0) {
                expansionHook = c.getSimpleName() + "." + t[1];
                return;
            }
        }
    }

    // ---- status for the app ----
    private static final java.util.LinkedHashSet<String> WINDOWS = new java.util.LinkedHashSet<>();
    private static volatile int shadeWindows, opens, kicks, plays, lastRows;
    private static volatile long lastOpenAt, lastPlayAt;
    private static volatile String expansionHook = "none", lastRowNames = "";

    static void noteWindow(String title) {
        synchronized (WINDOWS) {
            if (WINDOWS.size() < 25) WINDOWS.add(title);
        }
    }

    static void putStatus(android.os.Bundle st) {
        synchronized (WINDOWS) {
            st.putString("windows", String.join(",", WINDOWS));
        }
        st.putString("shadeWindows", String.valueOf(shadeWindows));
        st.putString("opens", String.valueOf(opens));
        st.putString("kicks", String.valueOf(kicks));
        st.putString("plays", String.valueOf(plays));
        st.putString("lastOpenAt", String.valueOf(lastOpenAt));
        st.putString("lastPlayAt", String.valueOf(lastPlayAt));
        st.putString("lastRows", String.valueOf(lastRows));
        st.putString("rowNames", lastRowNames);
        st.putString("expansionHook", expansionHook);
    }

    static void watch(final View root, String title) {
        if (title == null || !title.toLowerCase(Locale.US).contains("notificationshade")) return;
        shadeWindows++;
        new ShadeStyle(root).attach();
    }

    private final View root;
    private boolean wasShown;
    private long handledKick;
    private List<View> rows = Collections.emptyList();
    /** Per row: ms after startedAt when its own motion begins (rows that show up late start late). */
    private final java.util.IdentityHashMap<View, Long> rowStart = new java.util.IdentityHashMap<>();
    /** Rows that appear within this time after the open (notifications, often) still join. */
    private static final long JOIN_WINDOW = 700;
    private long startedAt = -1;
    private int playingStyle, playingSpeed;

    private ShadeStyle(View root) {
        this.root = root;
    }

    private void attach() {
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                try {
                    frame();
                } catch (Throwable t) {
                    stop();
                    Bridge.log("style: frame failed: " + t);
                }
                return true;
            }
        });
    }

    private void frame() {
        boolean shown = root.isShown() && root.getHeight() > 0 && root.getWindowVisibility() == View.VISIBLE;
        long kick = kickAt;
        boolean kicked = kick != handledKick && SystemClock.uptimeMillis() - kick < 300;
        handledKick = kick;
        if (shown && !wasShown) {
            opens++;
            lastOpenAt = System.currentTimeMillis();
            if (ShadeSettle.debug) Bridge.log("style: shade window shown (style " + StyleAnim.NAMES[style] + ")");
        }
        if (style != StyleAnim.NONE && shown && (!wasShown || (kicked && startedAt < 0))) start();
        if (!shown && wasShown) stop();
        wasShown = shown;
        if (startedAt < 0) return;
        long t = SystemClock.uptimeMillis() - startedAt;
        if (t < JOIN_WINDOW) join(t);
        long end = 0;
        long dur = StyleAnim.duration(playingStyle, playingSpeed);
        for (int i = 0; i < rows.size(); i++) {
            View v = rows.get(i);
            Long st = rowStart.get(v);
            long s0 = st == null ? 0 : st;
            StyleAnim.apply(v, playingStyle, i, StyleAnim.progress(playingStyle, playingSpeed, 0, t - s0));
            end = Math.max(end, s0 + dur);
        }
        if (t >= Math.max(end, JOIN_WINDOW)) stop();
        else root.postInvalidateOnAnimation();
    }

    private void start() {
        List<View> found = new ArrayList<>();
        collect(root, found, root.getWidth(), root.getHeight());
        if (found.isEmpty()) {
            lastRows = 0;
            if (ShadeSettle.debug) Bridge.log("style: no rows found in the shade");
            return;
        }
        final int[] loc = new int[2];
        final java.util.IdentityHashMap<View, Integer> ys = new java.util.IdentityHashMap<>();
        for (View v : found) {
            v.getLocationInWindow(loc);
            ys.put(v, loc[1] * 4 + (loc[0] > root.getWidth() / 2 ? 1 : 0));
        }
        found.sort((a, b) -> Integer.compare(ys.get(a), ys.get(b)));
        if (found.size() > 40) found = new ArrayList<>(found.subList(0, 40));
        rows = found;
        rowStart.clear();
        long stg = StyleAnim.stagger(style, speed);
        for (int i = 0; i < found.size(); i++) rowStart.put(found.get(i), i * stg);
        plays++;
        lastPlayAt = System.currentTimeMillis();
        lastRows = found.size();
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < Math.min(14, found.size()); i++) {
            if (i > 0) names.append(',');
            names.append(found.get(i).getClass().getSimpleName());
        }
        lastRowNames = names.toString();
        playingStyle = style;
        playingSpeed = speed;
        startedAt = SystemClock.uptimeMillis();
        if (ShadeSettle.debug) Bridge.log("style: " + StyleAnim.NAMES[playingStyle] + " on " + rows.size() + " rows");
        for (int i = 0; i < rows.size(); i++) StyleAnim.apply(rows.get(i), playingStyle, i, 0f);
        root.postInvalidateOnAnimation();
    }

    /** Adds rows that became visible after the open started; they start now, staggered top to bottom. */
    private void join(long t) {
        List<View> found = new ArrayList<>();
        collect(root, found, root.getWidth(), root.getHeight());
        List<View> fresh = new ArrayList<>();
        for (View v : found) if (!rowStart.containsKey(v) && !insideRow(v)) fresh.add(v);
        if (fresh.isEmpty() || rows.size() >= 50) return;
        final int[] loc = new int[2];
        final java.util.IdentityHashMap<View, Integer> ys = new java.util.IdentityHashMap<>();
        for (View v : fresh) {
            v.getLocationInWindow(loc);
            ys.put(v, loc[1]);
        }
        fresh.sort((a, b) -> Integer.compare(ys.get(a), ys.get(b)));
        if (rows == Collections.<View>emptyList() || !(rows instanceof ArrayList)) rows = new ArrayList<>(rows);
        long stg = StyleAnim.stagger(playingStyle, playingSpeed);
        // Continue the cascade: never earlier than the last row's slot.
        long next = t;
        for (Long v : rowStart.values()) next = Math.max(next, v + stg);
        next = Math.min(next, t + 2 * stg);
        StringBuilder names = new StringBuilder();
        for (View v : fresh) {
            rows.add(v);
            rowStart.put(v, next);
            next += stg;
            StyleAnim.apply(v, playingStyle, rows.size() - 1, 0f);
            if (names.length() < 300) names.append(v.getClass().getSimpleName()).append(',');
        }
        lastRows = rows.size();
        if (ShadeSettle.debug) Bridge.log("style: +" + fresh.size() + " late rows at " + t + "ms: " + names);
    }

    private boolean insideRow(View v) {
        for (android.view.ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) {
            if (rowStart.containsKey(p)) return true;
        }
        return false;
    }

    private void stop() {
        for (View v : rows) StyleAnim.reset(v);
        rows = Collections.emptyList();
        rowStart.clear();
        startedAt = -1;
    }

    private void collect(View v, List<View> out, int ww, int wh) {
        if (out.size() > 80 || v.getVisibility() != View.VISIBLE || v.getWidth() == 0 || v.getHeight() == 0) return;
        String cls = v.getClass().getName();
        // Backgrounds and scrims aren't rows.
        if (cls.contains("Gradation") || cls.contains("Scrim") || cls.contains("Blur")) return;
        float d = v.getResources().getDisplayMetrics().density;
        // Notification cards: laid out at full size and clipped, so judge them by their visible height.
        if (cls.endsWith("ExpandableNotificationRow") || cls.endsWith("NotificationShelf")
                || cls.contains("FooterView") || cls.contains("SectionHeaderView")) {
            float vh = StyleAnim.visualHeight(v);
            if (v.getAlpha() > 0f && vh >= 16 * d && v.getWidth() >= ww / 5) out.add(v);
            return;
        }
        boolean small = v.getHeight() <= wh / 4 && v.getHeight() >= 16 * d;
        if (v != root && small && v.getWidth() >= ww / 5) {
            out.add(v);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out, ww, wh);
        }
    }
}
