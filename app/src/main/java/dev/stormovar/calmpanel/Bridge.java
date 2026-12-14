package dev.stormovar.calmpanel;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;

import java.util.Locale;

import de.robv.android.xposed.XposedBridge;

/** Settings shared between the module app and the hooks in System UI, plus the debug log. */
final class Bridge {

    static final String AUTHORITY = "dev.stormovar.calmpanel.settings";
    static final Uri URI = Uri.parse("content://" + AUTHORITY);
    static final String PREFS = "settings", LOG_FILE = "debug-log.txt";
    static final String[] KEYS = {"enabled", "springs", "curves", "stretch", "debug"};

    /** Defaults: everything on except debug. */
    static boolean def(String key) {
        return !"debug".equals(key);
    }

    static Bundle read(SharedPreferences p) {
        Bundle b = new Bundle();
        for (String k : KEYS) b.putBoolean(k, p.getBoolean(k, def(k)));
        b.putInt("style", p.getInt("style", StyleAnim.NONE));
        b.putInt("speed", p.getInt("speed", 1));
        return b;
    }

    // ---- hook side ----
    static volatile Context context;
    private static volatile Bundle config;
    private static long configAt;

    static Bundle config() {
        Context c = context;
        long now = SystemClock.uptimeMillis();
        if (c != null && (configAt == 0 || now - configAt > 3000)) {
            configAt = now;
            try {
                Bundle b = c.getContentResolver().call(URI, "get", null, null);
                if (b != null) config = b;
            } catch (Throwable t) {
                XposedBridge.log(MainHook.TAG + "could not read settings: " + t);
            }
        }
        return config;
    }

    static boolean on(Bundle b, String key) {
        return b == null ? def(key) : b.getBoolean(key, def(key));
    }

    static void log(String s) {
        XposedBridge.log(MainHook.TAG + s);
        Context c = context;
        if (c == null) return;
        try {
            c.getContentResolver().call(URI, "log",
                    new java.text.SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new java.util.Date()) + " " + s, null);
        } catch (Throwable ignored) {
        }
    }
}
