package dev.stormovar.calmpanel;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;

import java.util.Locale;

import de.robv.android.xposed.XposedBridge;

/**
 * Settings shared between the module app and the hooks in System UI, plus the debug log and status.
 *
 * Two routes, because System UI may not be allowed to see the app's provider:
 * <ul>
 * <li>the app's content provider ("get", "log", "status"), and</li>
 * <li>Settings.Global keys "calmpanel_*", which the app writes with root and anyone can read.</li>
 * </ul>
 * Every log line also goes to logcat (tag CalmPanel), which the app collects with root when saving.
 */
final class Bridge {

    static final String AUTHORITY = "dev.stormovar.calmpanel.settings";
    static final Uri URI = Uri.parse("content://" + AUTHORITY);
    static final String PREFS = "settings", LOG_FILE = "debug-log.txt", LOGCAT_TAG = "CalmPanel";
    static final String[] KEYS = {"enabled", "springs", "curves", "stretch", "debug"};
    static final String[] INT_KEYS = {"style", "speed"};
    static final String GLOBAL_PREFIX = "calmpanel_";

    /** Defaults: everything on except debug. */
    static boolean def(String key) {
        return !"debug".equals(key);
    }

    static int defInt(String key) {
        return "speed".equals(key) ? 1 : 0;
    }

    static Bundle read(SharedPreferences p) {
        Bundle b = new Bundle();
        for (String k : KEYS) b.putBoolean(k, p.getBoolean(k, def(k)));
        for (String k : INT_KEYS) b.putInt(k, p.getInt(k, defInt(k)));
        b.putLong("stamp", p.getLong("stamp", 0));
        return b;
    }

    // ---- hook side ----
    static volatile Context context;
    private static volatile Bundle config;
    private static long configAt;
    /** Where the last settings came from: "app", "global", "defaults", plus the last error. */
    static volatile String source = "defaults", lastError = "";

    static Bundle config() {
        Context c = context;
        long now = SystemClock.uptimeMillis();
        if (c != null && (configAt == 0 || now - configAt > 3000)) {
            configAt = now;
            Bundle b = null;
            try {
                b = c.getContentResolver().call(URI, "get", null, null);
                if (b != null) source = "app";
                else lastError = "provider returned nothing (app not visible to System UI?)";
            } catch (Throwable t) {
                lastError = "provider: " + t;
            }
            if (b == null) b = fromGlobal(c);
            if (b != null) config = b;
        }
        return config;
    }

    /** Settings.Global copy written by the app with root; null when never written. */
    private static Bundle fromGlobal(Context c) {
        try {
            android.content.ContentResolver r = c.getContentResolver();
            if (Settings.Global.getString(r, GLOBAL_PREFIX + "enabled") == null) return null;
            Bundle b = new Bundle();
            for (String k : KEYS) b.putBoolean(k, Settings.Global.getInt(r, GLOBAL_PREFIX + k, def(k) ? 1 : 0) != 0);
            for (String k : INT_KEYS) b.putInt(k, Settings.Global.getInt(r, GLOBAL_PREFIX + k, defInt(k)));
            source = "global";
            return b;
        } catch (Throwable t) {
            lastError += " | global: " + t;
            return null;
        }
    }

    static boolean on(Bundle b, String key) {
        return b == null ? def(key) : b.getBoolean(key, def(key));
    }

    static void log(String s) {
        XposedBridge.log(MainHook.TAG + s);
        android.util.Log.i(LOGCAT_TAG, s);
        Context c = context;
        if (c == null) return;
        try {
            c.getContentResolver().call(URI, "log",
                    new java.text.SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new java.util.Date()) + " " + s, null);
        } catch (Throwable ignored) {
        }
    }

    /** Status line for the app's status card; also in logcat as "STATUS ..." for the root route. */
    static void status(Bundle st) {
        StringBuilder sb = new StringBuilder("STATUS");
        for (String k : st.keySet()) sb.append(' ').append(k).append('=').append(String.valueOf(st.get(k)).replace(' ', '_'));
        android.util.Log.i(LOGCAT_TAG, sb.toString());
        Context c = context;
        if (c == null) return;
        try {
            c.getContentResolver().call(URI, "status", null, st);
        } catch (Throwable ignored) {
        }
    }
}
