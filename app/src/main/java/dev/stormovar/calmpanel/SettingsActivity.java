package dev.stormovar.calmpanel;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Switches for each part of the fix, plus saving / clearing the debug log. */
public class SettingsActivity extends Activity {

    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(Bridge.PREFS, Context.MODE_PRIVATE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, dp(48), pad, pad);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(30);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        box.addView(title);
        box.addView(note("The quick panel and notifications settle without the overshoot jiggle. "
                + "Changes apply within a few seconds, no restart needed."));

        box.addView(toggle("enabled", "No overshoot", "Master switch"));
        box.addView(toggle("springs", "Damp springs", "System UI's bouncy springs stop at their target instead of passing it"));
        box.addView(toggle("curves", "Clamp curves", "Animation curves that shoot past the end stop at the end"));
        box.addView(toggle("stretch", "No pull stretch", "Pulling the panel further down doesn't stretch it"));
        box.addView(toggle("debug", "Debug log", "Logs every spring and curve that was changed, and what moves while the shade opens"));

        Button save = new Button(this);
        save.setText("Save debug log to Downloads");
        save.setOnClickListener(v -> saveLog());
        box.addView(save);
        Button clear = new Button(this);
        clear.setText("Clear debug log");
        clear.setOnClickListener(v -> {
            new java.io.File(getFilesDir(), Bridge.LOG_FILE).delete();
            Toast.makeText(this, "Debug log cleared", Toast.LENGTH_SHORT).show();
        });
        box.addView(clear);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        setContentView(sv);
    }

    private View toggle(String key, String label, String sub) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(17);
        texts.addView(t);
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextSize(13);
        s.setAlpha(0.7f);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(prefs.getBoolean(key, Bridge.def(key)));
        sw.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean(key, on).apply());
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    private TextView note(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(14);
        t.setAlpha(0.75f);
        t.setPadding(0, dp(8), 0, dp(16));
        return t;
    }

    private void saveLog() {
        java.io.File f = new java.io.File(getFilesDir(), Bridge.LOG_FILE);
        if (!f.exists()) {
            Toast.makeText(this, "The log is empty. Turn on Debug log, open the panel a few times, then save.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, "CalmQuickPanel-debug.txt");
            v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/");
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
                out.write(java.nio.file.Files.readAllBytes(f.toPath()));
            }
            Toast.makeText(this, "Saved to Downloads", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Could not save: " + e, Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
