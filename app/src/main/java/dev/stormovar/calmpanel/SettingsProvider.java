package dev.stormovar.calmpanel;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/** "get" returns the settings to System UI, "log" appends to the debug log. */
public class SettingsProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context c = getContext();
        if (c == null) return null;
        if ("get".equals(method)) return Bridge.read(c.getSharedPreferences(Bridge.PREFS, Context.MODE_PRIVATE));
        if ("status".equals(method) && extras != null) {
            SharedPreferences st = c.getSharedPreferences("status", Context.MODE_PRIVATE);
            SharedPreferences.Editor e = st.edit().clear();
            for (String k : extras.keySet()) e.putString(k, String.valueOf(extras.get(k)));
            e.putLong("_receivedAt", System.currentTimeMillis()).apply();
            return null;
        }
        if ("log".equals(method) && arg != null && arg.length() < 20_000) {
            try {
                java.io.File f = new java.io.File(c.getFilesDir(), Bridge.LOG_FILE);
                if (f.length() > 200_000) {
                    java.util.List<String> lines = java.nio.file.Files.readAllLines(f.toPath());
                    int keep = Math.min(lines.size(), 600);
                    java.nio.file.Files.write(f.toPath(), lines.subList(lines.size() - keep, lines.size()));
                }
                try (java.io.FileWriter w = new java.io.FileWriter(f, true)) {
                    w.write(arg + "\n");
                }
            } catch (java.io.IOException ignored) {
            }
        }
        return null;
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
