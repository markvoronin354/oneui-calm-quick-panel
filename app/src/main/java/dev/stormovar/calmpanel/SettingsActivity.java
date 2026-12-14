package dev.stormovar.calmpanel;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings, Material 3 Expressive with framework views only (same kit as the sibling modules).
 * The hooks in System UI read these through {@link SettingsProvider} every few seconds.
 */
public class SettingsActivity extends Activity {

    private SharedPreferences prefs;
    private M3.Colors col;
    private View optionsBox;
    private final List<Runnable> refreshers = new ArrayList<>();
    private final List<View> demoBefore = new ArrayList<>(), demoAfter = new ArrayList<>();

    @Override
    protected void onCreate(Bundle state) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(state);
        prefs = getSharedPreferences(Bridge.PREFS, Context.MODE_PRIVATE);
        col = new M3.Colors(this);
        setupWindow();

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);

        content.addView(hero());
        content.addView(demo(), lp(-1, dp(260), 24));
        content.addView(masterCard(), lp(-1, -2, 12));

        content.addView(sectionLabel("Status"));
        content.addView(statusCard());

        content.addView(sectionLabel("Pull-down style"));
        content.addView(stylePreview(), lp(-1, dp(300), 0));
        content.addView(stylePicker(), lp(-1, -2, 12));
        content.addView(speedPicker(), lp(-1, -2, 12));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        optionsBox = box;

        box.addView(sectionLabel("What gets calmed"));
        List<View> opts = new ArrayList<>();
        opts.add(switchRow("springs", "Damp springs", "System UI's bouncy springs stop at their target instead of passing it"));
        opts.add(switchRow("curves", "Clamp curves", "Animation curves that shoot past the end stop at the end"));
        opts.add(switchRow("stretch", "No pull stretch", "Pulling the panel further down doesn't stretch it"));
        box.addView(group(opts));

        box.addView(sectionLabel("Debug"));
        List<View> dbg = new ArrayList<>();
        dbg.add(switchRow("debug", "Debug log", "Logs each spring and curve that was changed, and what moves while the panel opens"));
        dbg.add(actionRow("Save debug log to Downloads", "Saves CalmQuickPanel-debug.txt to attach in chat", this::saveLog));
        dbg.add(actionRow("Clear debug log", "Start fresh before the next test", this::clearLog));
        box.addView(group(dbg));

        TextView foot = M3.text(this, "Changes reach System UI within a few seconds. No restart needed. "
                + "The pull-down style plays each time the panel starts opening.", 13, 400, col.onSurfaceVariant);
        foot.setGravity(Gravity.CENTER);
        foot.setLineSpacing(0, 1.25f);
        box.addView(foot, lp(-1, -2, 28));
        content.addView(box);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(col.surface);
        sv.setClipToPadding(false);
        sv.addView(content, new ViewGroup.LayoutParams(-1, -2));
        int side = dp(16);
        sv.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets b = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            content.setPadding(side + b.left, b.top + dp(12), side + b.right, b.bottom + dp(32));
            return WindowInsets.CONSUMED;
        });
        setContentView(sv);
        prefs.registerOnSharedPreferenceChangeListener(prefListener);
        syncRoot();
        optionsBox.setAlpha(on("enabled") ? 1f : 0.55f);
        sv.postDelayed(this::playDemo, 450);
    }

    private boolean on(String key) {
        return prefs.getBoolean(key, Bridge.def(key));
    }

    private void set(String key, boolean v) {
        prefs.edit().putBoolean(key, v).apply();
    }

    private void setupWindow() {
        Window w = getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
        w.getDecorView().setBackgroundColor(col.surface);
        WindowInsetsController c = w.getInsetsController();
        if (c != null) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            c.setSystemBarsAppearance(col.dark ? 0 : light, light);
        }
    }

    private View hero() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding(dp(8), dp(28), dp(8), 0);
        String version = "";
        try {
            version = " · v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        TextView chip = M3.text(this, "Xposed module" + version, 13, 600, col.onTertiaryContainer);
        chip.setPadding(dp(14), dp(8), dp(14), dp(8));
        chip.setBackground(M3.rounded(col.tertiaryContainer, dp(50)));
        h.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        TextView title = M3.text(this, "Calm quick\npanel", 52, 800, col.onSurface);
        title.setLetterSpacing(-0.03f);
        title.setLineSpacing(0, 0.92f);
        title.setPadding(0, dp(18), 0, 0);
        h.addView(title);
        TextView sub = M3.text(this, "The quick panel settles into place without the overshoot jiggle, and opens with the pull-down style you pick.",
                17, 400, col.onSurfaceVariant);
        sub.setLineSpacing(0, 1.2f);
        sub.setPadding(0, dp(12), dp(24), 0);
        h.addView(sub);
        return h;
    }

    /** Two tiny panels opening side by side: One UI's overshoot vs the calm settle. Tap to replay. */
    private View demo() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(M3.rounded(col.surfaceContainer, dp(32)));
        card.addView(miniPanel("Before", false, demoBefore), new LinearLayout.LayoutParams(0, -1, 1f));
        View gap = new View(this);
        card.addView(gap, new LinearLayout.LayoutParams(dp(12), 1));
        card.addView(miniPanel("Calm", true, demoAfter), new LinearLayout.LayoutParams(0, -1, 1f));
        card.setClickable(true);
        card.setContentDescription("Animation preview, tap to replay");
        card.setOnClickListener(v -> {
            M3.tick(v);
            playDemo();
        });
        return card;
    }

    private View miniPanel(String label, boolean calm, List<View> items) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(12), dp(12), dp(12), dp(12));
        p.setBackground(M3.rounded(calm ? col.primaryContainer : col.surfaceContainerHighest, dp(22)));
        p.setClipChildren(false);
        TextView t = M3.text(this, label, 13, 700, calm ? col.onPrimaryContainer : col.onSurfaceVariant);
        p.addView(t);
        int accent = calm ? col.primary : col.outline;
        // tiles row, slider, two notification cards
        LinearLayout tiles = new LinearLayout(this);
        for (int i = 0; i < 4; i++) {
            View dot = new View(this);
            dot.setBackground(M3.rounded(M3.alpha(accent, i < 2 ? 0.9f : 0.35f), dp(10)));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(20), 1f);
            if (i > 0) l.leftMargin = dp(5);
            tiles.addView(dot, l);
        }
        p.addView(tiles, lp(-1, -2, 12));
        items.add(tiles);
        View slider = new View(this);
        slider.setBackground(M3.rounded(M3.alpha(accent, 0.7f), dp(8)));
        p.addView(slider, lp(-1, dp(14), 10));
        items.add(slider);
        for (int i = 0; i < 2; i++) {
            View n = new View(this);
            n.setBackground(M3.rounded(M3.alpha(calm ? col.onPrimaryContainer : col.onSurface, 0.14f), dp(12)));
            p.addView(n, lp(-1, dp(36), 10));
            items.add(n);
        }
        return p;
    }

    private void playDemo() {
        animateItems(demoBefore, false);
        animateItems(demoAfter, true);
    }

    private void animateItems(List<View> items, boolean calm) {
        for (int i = 0; i < items.size(); i++) {
            View v = items.get(i);
            float from = -dp(10) * (i + 1);
            v.setTranslationY(from);
            v.setAlpha(0f);
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(calm ? 520 : 620);
            a.setStartDelay(i * 30L);
            a.setInterpolator(calm ? new DecelerateInterpolator(2.2f) : new OvershootInterpolator(3.2f + i * 0.6f));
            a.addUpdateListener(an -> {
                float f = (float) an.getAnimatedValue();
                v.setTranslationY(from * (1f - f));
                v.setAlpha(Math.min(1f, Math.max(0f, f * 2.5f)));
            });
            a.start();
        }
    }

    // ---- pull-down styles -------------------------------------------------------------------------

    private final List<View> styleRows = new ArrayList<>();
    private final List<Runnable> styleRefreshers = new ArrayList<>();
    private ValueAnimator stylePlayer;

    private int prefInt(String k, int def) {
        return prefs.getInt(k, def);
    }

    /** A mock shade (header, tiles, brightness, notifications) that plays the selected style. Tap to replay. */
    private View stylePreview() {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(M3.rounded(col.surfaceContainer, dp(32)));
        frame.setClipToOutline(true);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(18), dp(18), dp(18), dp(18));
        p.setClipChildren(false);
        int accent = col.primary;
        // header: clock + date
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(M3.text(this, "9:42", 22, 700, col.onSurface));
        TextView date = M3.text(this, "  Mon, Dec 14", 13, 500, col.onSurfaceVariant);
        header.addView(date);
        p.addView(header);
        styleRows.add(header);
        for (int r = 0; r < 2; r++) {
            LinearLayout tiles = new LinearLayout(this);
            for (int i = 0; i < 5; i++) {
                View dot = new View(this);
                boolean lit = r == 0 ? i < 3 : i == 1;
                dot.setBackground(M3.rounded(lit ? accent : col.surfaceContainerHighest, dp(16)));
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(30), 1f);
                if (i > 0) l.leftMargin = dp(8);
                tiles.addView(dot, l);
            }
            p.addView(tiles, lp(-1, -2, r == 0 ? 14 : 8));
            styleRows.add(tiles);
        }
        FrameLayout slider = new FrameLayout(this);
        slider.setBackground(M3.rounded(col.surfaceContainerHighest, dp(14)));
        View fill = new View(this);
        fill.setBackground(M3.rounded(M3.alpha(accent, 0.85f), dp(14)));
        slider.addView(fill, new FrameLayout.LayoutParams(dp(150), -1));
        p.addView(slider, lp(-1, dp(26), 12));
        styleRows.add(slider);
        for (int i = 0; i < 3; i++) {
            LinearLayout n = new LinearLayout(this);
            n.setGravity(Gravity.CENTER_VERTICAL);
            n.setPadding(dp(12), 0, dp(12), 0);
            n.setBackground(M3.rounded(col.surfaceContainerHigh, dp(16)));
            View icon = new View(this);
            icon.setBackground(M3.rounded(M3.alpha(accent, 0.6f), dp(8)));
            n.addView(icon, new LinearLayout.LayoutParams(dp(16), dp(16)));
            View line = new View(this);
            line.setBackground(M3.rounded(M3.alpha(col.onSurface, 0.16f), dp(4)));
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(0, dp(8), 1f);
            ll.leftMargin = dp(10);
            ll.rightMargin = dp(40 + 20 * i);
            n.addView(line, ll);
            p.addView(n, lp(-1, dp(40), 8));
            styleRows.add(n);
        }
        frame.addView(p, new FrameLayout.LayoutParams(-1, -1));
        TextView hint = M3.text(this, "Tap to replay", 12, 600, col.onSurfaceVariant);
        hint.setPadding(dp(10), dp(4), dp(10), dp(4));
        hint.setBackground(M3.rounded(col.surfaceContainerHighest, dp(12)));
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        hl.topMargin = dp(18);
        hl.rightMargin = dp(18);
        frame.addView(hint, hl);
        frame.setClickable(true);
        frame.setContentDescription("Pull-down style preview, tap to replay");
        frame.setOnClickListener(v -> {
            M3.tick(v);
            playStyle();
        });
        frame.postDelayed(this::playStyle, 900);
        return frame;
    }

    private void playStyle() {
        if (stylePlayer != null) stylePlayer.cancel();
        int style = prefInt("style", StyleAnim.NONE), speed = prefInt("speed", 1);
        if (style == StyleAnim.NONE) {
            // One UI: just a plain slide of the whole mock, so the card still reacts.
            for (View v : styleRows) StyleAnim.reset(v);
            View panel = (View) styleRows.get(0).getParent();
            panel.setTranslationY(-dp(40));
            panel.setAlpha(0f);
            panel.animate().translationY(0).alpha(1f).setDuration(320).setInterpolator(new DecelerateInterpolator(2f)).start();
            return;
        }
        long total = StyleAnim.total(style, speed, styleRows.size());
        for (int i = 0; i < styleRows.size(); i++) StyleAnim.apply(styleRows.get(i), style, i, 0f);
        stylePlayer = ValueAnimator.ofFloat(0f, 1f);
        stylePlayer.setDuration(total);
        stylePlayer.setInterpolator(null);
        stylePlayer.addUpdateListener(a -> {
            long t = a.getCurrentPlayTime();
            for (int i = 0; i < styleRows.size(); i++) {
                StyleAnim.apply(styleRows.get(i), style, i, a.getAnimatedFraction() >= 1f ? 1f : StyleAnim.progress(style, speed, i, t));
            }
        });
        stylePlayer.start();
    }

    /** Two-column grid of style cards. */
    private View stylePicker() {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        LinearLayout line = null;
        for (int i = 0; i < StyleAnim.NAMES.length; i++) {
            if (i % 2 == 0) {
                line = new LinearLayout(this);
                g.addView(line, lp(-1, -2, i == 0 ? 0 : 8));
            }
            View card = styleCard(i);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i % 2 == 1) l.leftMargin = dp(8);
            line.addView(card, l);
        }
        return g;
    }

    private View styleCard(int idx) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(16), dp(18));
        GradientDrawable bg = M3.rounded(col.surfaceContainerHigh, dp(24));
        c.setBackground(bg);
        TextView name = M3.text(this, StyleAnim.NAMES[idx], 17, 700, col.onSurface);
        TextView hint = M3.text(this, StyleAnim.HINTS[idx], 13, 400, col.onSurfaceVariant);
        hint.setPadding(0, dp(4), 0, 0);
        hint.setLineSpacing(0, 1.15f);
        c.addView(name);
        c.addView(hint);
        Runnable paint = () -> {
            boolean sel = prefInt("style", StyleAnim.NONE) == idx;
            bg.setColor(sel ? col.primaryContainer : col.surfaceContainerHigh);
            bg.setCornerRadius(dp(sel ? 32 : 20));
            name.setTextColor(sel ? col.onPrimaryContainer : col.onSurface);
            hint.setTextColor(sel ? M3.alpha(col.onPrimaryContainer, 0.8f) : col.onSurfaceVariant);
            c.setSelected(sel);
            c.setStateDescription(sel ? "Selected" : "Not selected");
        };
        styleRefreshers.add(paint);
        paint.run();
        c.setContentDescription(StyleAnim.NAMES[idx] + ", " + StyleAnim.HINTS[idx]);
        c.setClickable(true);
        c.setOnClickListener(v -> {
            M3.tick(v);
            prefs.edit().putInt("style", idx).apply();
            for (Runnable r : styleRefreshers) r.run();
            playStyle();
        });
        return c;
    }

    /** Quick / Normal / Relaxed, connected button group. */
    private View speedPicker() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = M3.text(this, "Speed", 15, 600, col.onSurfaceVariant);
        label.setPadding(dp(8), 0, dp(16), 0);
        row.addView(label);
        LinearLayout seg = new LinearLayout(this);
        List<Runnable> paints = new ArrayList<>();
        for (int i = 0; i < StyleAnim.SPEEDS.length; i++) {
            final int idx = i;
            TextView b = M3.text(this, StyleAnim.SPEEDS[i], 15, 600, col.onSurface);
            b.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable();
            b.setBackground(bg);
            Runnable paint = () -> {
                boolean sel = prefInt("speed", 1) == idx;
                bg.setColor(sel ? col.primary : col.surfaceContainerHigh);
                float big = dp(24), small = dp(8);
                float l = idx == 0 || sel ? big : small, r = idx == StyleAnim.SPEEDS.length - 1 || sel ? big : small;
                bg.setCornerRadii(new float[]{l, l, r, r, r, r, l, l});
                b.setTextColor(sel ? col.onPrimary : col.onSurface);
                b.setStateDescription(sel ? "Selected" : "Not selected");
            };
            paints.add(paint);
            paint.run();
            b.setClickable(true);
            b.setOnClickListener(v -> {
                M3.tick(v);
                prefs.edit().putInt("speed", idx).apply();
                for (Runnable r : paints) r.run();
                playStyle();
            });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(48), 1f);
            if (i > 0) l.leftMargin = dp(3);
            seg.addView(b, l);
        }
        row.addView(seg, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    private TextView sectionLabel(String s) {
        TextView t = M3.text(this, s, 22, 700, col.primary);
        t.setPadding(dp(8), dp(36), dp(8), dp(14));
        return t;
    }

    private View masterCard() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(24), dp(22), dp(20), dp(22));
        boolean start = on("enabled");
        GradientDrawable bg = M3.rounded(start ? col.primaryContainer : col.surfaceContainerHighest, dp(32));
        row.setBackground(bg);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = M3.text(this, "No overshoot", 20, 700, col.onSurface);
        TextView sub = M3.text(this, "", 14, 400, col.onSurfaceVariant);
        sub.setPadding(0, dp(6), 0, 0);
        texts.addView(title);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        M3Switch sw = new M3Switch(this, col);
        row.addView(sw);
        final int[] curBg = {start ? col.primaryContainer : col.surfaceContainerHighest};
        final ValueAnimator[] colorAnim = {null};
        Runnable paint = () -> {
            boolean on = on("enabled");
            title.setTextColor(on ? col.onPrimaryContainer : col.onSurface);
            sub.setTextColor(on ? M3.alpha(col.onPrimaryContainer, 0.8f) : col.onSurfaceVariant);
            sub.setText(on ? "On · the panel settles calmly" : "Off · One UI's own bounce");
            row.setStateDescription(on ? "On" : "Off");
            int from = curBg[0], to = on ? col.primaryContainer : col.surfaceContainerHighest;
            if (colorAnim[0] != null) colorAnim[0].cancel();
            colorAnim[0] = M3.spring(0f, 1f, M3.EFFECTS_DAMPING, 400f, p -> {
                curBg[0] = M3.mix(from, to, p);
                bg.setColor(curBg[0]);
            });
        };
        sw.setOn(start, false);
        paint.run();
        sw.setListener(on -> {
            set("enabled", on);
            paint.run();
            optionsBox.animate().alpha(on ? 1f : 0.55f).setDuration(220).start();
        });
        row.setOnClickListener(v -> sw.toggle());
        hookPress(row, bg, dp(32), dp(20), sw);
        return row;
    }

    private View group(List<View> rows) {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < rows.size(); i++) {
            View r = rows.get(i);
            GradientDrawable bg = (GradientDrawable) r.getBackground();
            bg.setCornerRadii(M3.groupRadii(dp(28), dp(8), i == 0, i == rows.size() - 1));
            g.addView(r, lp(-1, -2, i == 0 ? 0 : 3));
        }
        return g;
    }

    private View switchRow(String key, String label, String hint) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(18), dp(18), dp(18));
        row.setBackground(M3.rounded(col.surfaceContainerHigh, dp(8)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(M3.text(this, label, 17, 600, col.onSurface));
        TextView h = M3.text(this, hint, 13, 400, col.onSurfaceVariant);
        h.setPadding(0, dp(4), dp(8), 0);
        h.setLineSpacing(0, 1.15f);
        texts.addView(h);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        M3Switch sw = new M3Switch(this, col);
        row.addView(sw);
        sw.setOn(on(key), false);
        row.setContentDescription(label);
        row.setStateDescription(on(key) ? "On" : "Off");
        sw.setListener(v -> {
            set(key, v);
            row.setStateDescription(v ? "On" : "Off");
        });
        row.setOnClickListener(v -> sw.toggle());
        hookPress(row, null, 0, 0, sw);
        return row;
    }

    private void hookPress(View row, GradientDrawable bg, float rest, float pressed, M3Switch sw) {
        View.OnTouchListener morph = bg != null ? M3.morphListener(row, bg, rest, pressed) : null;
        row.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) sw.setPressedLook(true);
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) sw.setPressedLook(false);
            if (morph != null) morph.onTouch(v, e);
            return false;
        });
    }

    private View actionRow(String label, String hint, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(20), dp(18), dp(18), dp(18));
        row.setBackground(M3.rounded(col.surfaceContainerHigh, dp(8)));
        row.addView(M3.text(this, label, 17, 600, col.primary));
        TextView h = M3.text(this, hint, 13, 400, col.onSurfaceVariant);
        h.setPadding(0, dp(4), dp(8), 0);
        row.addView(h);
        row.setClickable(true);
        row.setOnClickListener(v -> {
            M3.confirm(v);
            action.run();
        });
        return row;
    }

    private void clearLog() {
        new java.io.File(getFilesDir(), Bridge.LOG_FILE).delete();
        Toast.makeText(this, "Debug log cleared", Toast.LENGTH_SHORT).show();
    }

    private void saveLog() {
        Toast.makeText(this, "Collecting the log...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String text = buildLog();
            String result;
            try {
                result = writeDownloads(text);
            } catch (Exception e) {
                result = null;
                final String err = String.valueOf(e);
                runOnUiThread(() -> {
                    Toast.makeText(this, "Could not save to Downloads (" + err + "), sharing instead", Toast.LENGTH_LONG).show();
                    share(text);
                });
            }
            if (result != null) {
                final String r = result;
                runOnUiThread(() -> Toast.makeText(this, "Saved " + r, Toast.LENGTH_LONG).show());
            }
        }, "SaveLog").start();
    }

    private String buildLog() {
        StringBuilder sb = new StringBuilder();
        String sysui = "?", me = "?";
        try {
            sysui = getPackageManager().getPackageInfo("com.android.systemui", 0).versionName;
            me = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        sb.append("Calm Quick Panel ").append(me).append(", System UI ").append(sysui).append(", Android ")
                .append(Build.VERSION.RELEASE).append(", ").append(Build.MODEL).append('\n');
        sb.append("Settings: ").append(Bridge.read(prefs)).append("\n\n==== STATUS ====\n");
        for (String l : statusLines()) sb.append(l).append('\n');
        java.util.Map<String, ?> st = getSharedPreferences("status", Context.MODE_PRIVATE).getAll();
        sb.append("raw: ").append(st).append('\n');
        sb.append("\n==== APP LOG (from System UI via provider) ====\n");
        java.io.File f = new java.io.File(getFilesDir(), Bridge.LOG_FILE);
        try {
            sb.append(f.exists() ? new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8) : "(empty)\n");
        } catch (Exception e) {
            sb.append("(could not read: ").append(e).append(")\n");
        }
        sb.append("\n==== LOGCAT (root) ====\n");
        Root.Result r = Root.logcat();
        sb.append(r.ok() || !r.out.isEmpty() ? r.out : "(root not available: " + r.out + ")\n");
        if (!r.ok()) sb.append("(exit ").append(r.code).append(")\n");
        return sb.toString();
    }

    private String writeDownloads(String text) throws Exception {
        String name = "CalmQuickPanel-debug-" + new java.text.SimpleDateFormat("HHmmss", java.util.Locale.US).format(new java.util.Date()) + ".txt";
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new java.io.IOException("MediaStore refused the file");
        try (java.io.OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new java.io.IOException("no output stream");
            out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        getContentResolver().update(uri, done, null, null);
        return "Download/" + name + " (" + text.length() / 1024 + " KB)";
    }

    private void share(String text) {
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(android.content.Intent.EXTRA_SUBJECT, "Calm Quick Panel debug log");
        i.putExtra(android.content.Intent.EXTRA_TEXT, text.length() > 200_000 ? text.substring(text.length() - 200_000) : text);
        startActivity(android.content.Intent.createChooser(i, "Share debug log"));
    }

    // ---- status --------------------------------------------------------------------------------

    private TextView statusText;
    private volatile String rootState = "checking root...";
    private String logcatStatus = "";
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable statusTick = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            ui.postDelayed(this, 3000);
        }
    };

    private final Runnable syncLater = this::syncRoot;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener = (sp, key) -> {
        ui.removeCallbacks(syncLater);
        ui.postDelayed(syncLater, 300);
    };

    private void syncRoot() {
        new Thread(() -> {
            Root.Result r = Root.syncGlobal(prefs);
            rootState = r.ok() && r.out.contains("synced") ? "root copy of settings: up to date"
                    : "root copy of settings: failed (" + r.out.trim() + ")";
            ui.post(this::refreshStatus);
        }, "RootSync").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.post(statusTick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(statusTick);
    }

    @Override
    protected void onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
        super.onDestroy();
    }

    private View statusCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(20), dp(18), dp(20), dp(18));
        c.setBackground(M3.rounded(col.surfaceContainerHigh, dp(28)));
        statusText = M3.text(this, "", 14, 400, col.onSurface);
        statusText.setLineSpacing(0, 1.3f);
        c.addView(statusText);
        TextView refresh = M3.text(this, "Check via root logcat", 15, 700, col.primary);
        refresh.setPadding(0, dp(12), 0, 0);
        refresh.setClickable(true);
        refresh.setOnClickListener(v -> {
            M3.tick(v);
            logcatStatus = "reading logcat...";
            refreshStatus();
            new Thread(() -> {
                Root.Result r = Root.logcat();
                String last = null;
                for (String l : r.out.split("\n")) if (l.contains("STATUS")) last = l;
                logcatStatus = last != null ? "logcat: " + last.substring(last.indexOf("STATUS"))
                        : r.ok() || r.code == 1 ? "logcat: no status from System UI yet. Restart System UI (button below) so it loads this version; also check the module is ticked for System UI in Vector"
                        : "logcat: root not available (" + r.out.trim() + ")";
                ui.post(this::refreshStatus);
            }).start();
        });
        c.addView(refresh);
        TextView restart = M3.text(this, "Restart System UI", 15, 700, col.onPrimary);
        restart.setGravity(Gravity.CENTER);
        restart.setBackground(M3.rounded(col.primary, dp(24)));
        restart.setClickable(true);
        restart.setOnClickListener(v -> {
            M3.confirm(v);
            Toast.makeText(this, "Restarting System UI...", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                Root.Result r = Root.run("killall com.android.systemui || pkill -f com.android.systemui", 15000);
                if (!r.ok()) ui.post(() -> Toast.makeText(this, "Could not restart System UI: " + r.out.trim(), Toast.LENGTH_LONG).show());
            }).start();
        });
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, dp(52));
        rl.topMargin = dp(14);
        c.addView(restart, rl);
        TextView note = M3.text(this, "After installing a new version, restart System UI once so it loads the new code. "
                + "Setting changes don't need a restart.", 12, 400, col.onSurfaceVariant);
        note.setPadding(0, dp(10), 0, 0);
        c.addView(note);
        return c;
    }

    private java.util.List<String> statusLines() {
        java.util.List<String> out = new ArrayList<>();
        SharedPreferences st = getSharedPreferences("status", Context.MODE_PRIVATE);
        long got = st.getLong("_receivedAt", 0);
        if (got == 0) {
            out.add("System UI: no word from the hook yet. Tap Restart System UI so it loads this version, "
                    + "then open the panel a couple of times.");
        } else {
            long age = (System.currentTimeMillis() - got) / 1000;
            String hv = st.getString("version", "older");
            String mine = "?";
            try {
                mine = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception ignored) {
            }
            if (!hv.equals(mine)) out.add("System UI is running hook " + hv + ", app is " + mine + ": restart System UI");
            out.add("System UI hook " + hv + ": loaded " + time(st.getString("loadedAt", "0")) + ", " + st.getString("hooks", "?")
                    + " hooks, last heard " + (age < 120 ? age + " s ago" : time(String.valueOf(got))));
            out.add("Settings seen by System UI: " + st.getString("source", "?") + ", style " + st.getString("style", "?"));
            String err = st.getString("error", "");
            if (!err.isEmpty() && !"app".equals(st.getString("source", ""))) out.add("Provider error: " + err);
            out.add("Shade window: " + st.getString("shadeWindows", "0") + " found, opened " + st.getString("opens", "0")
                    + " times (last " + time(st.getString("lastOpenAt", "0")) + "), expansion hook " + st.getString("expansionHook", "?"));
            out.add("Style played " + st.getString("plays", "0") + " times (last " + time(st.getString("lastPlayAt", "0"))
                    + ") on " + st.getString("lastRows", "0") + " rows: " + st.getString("rowNames", ""));
        }
        out.add(rootState);
        if (!logcatStatus.isEmpty()) out.add(logcatStatus);
        return out;
    }

    private static String time(String ms) {
        try {
            long t = Long.parseLong(ms);
            if (t <= 0) return "never";
            return new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date(t));
        } catch (Exception e) {
            return "?";
        }
    }

    private void refreshStatus() {
        if (statusText == null) return;
        statusText.setText(String.join("\n", statusLines()));
    }

    private LinearLayout.LayoutParams lp(int w, int h, int topDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h);
        l.topMargin = dp(topDp);
        return l;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
