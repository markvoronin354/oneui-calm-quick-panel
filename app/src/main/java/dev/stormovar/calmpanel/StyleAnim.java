package dev.stormovar.calmpanel;

import android.graphics.Camera;
import android.graphics.Matrix;
import android.view.View;

/**
 * Pull-down styles, shared by the hook in System UI and the preview in the app.
 * Uses only View.setAnimationMatrix and View.setTransitionAlpha: both sit on top of the view's own
 * translation / scale / alpha, so System UI's own animations keep working underneath.
 */
final class StyleAnim {

    static final int NONE = 0, CASCADE = 1, FADE_SCALE = 2, TILT = 3, DROP = 4, WEAVE = 5;
    static final String[] NAMES = {"One UI", "Cascade", "Fade & scale", "3D unfold", "Drop in", "Weave"};
    static final String[] HINTS = {
            "Samsung's own motion",
            "Rows slide down into place one after another",
            "Rows grow in softly from their centre",
            "Rows flip down from their top edge in 3D",
            "Rows fall from above and land gently",
            "Rows glide in from alternating sides"};
    static final String[] SPEEDS = {"Quick", "Normal", "Relaxed"};
    private static final float[] SPEED_MUL = {0.7f, 1f, 1.45f};

    private static final Camera CAMERA = new Camera();

    /** Duration of one row's motion, ms. */
    static long duration(int style, int speed) {
        float base = style == TILT ? 380f : style == DROP ? 400f : 320f;
        return Math.round(base * SPEED_MUL[clampSpeed(speed)]);
    }

    /** Delay between consecutive rows, ms. */
    static long stagger(int style, int speed) {
        float base = style == DROP ? 42f : style == TILT ? 36f : style == FADE_SCALE ? 24f : 30f;
        return Math.round(base * SPEED_MUL[clampSpeed(speed)]);
    }

    static int clampSpeed(int s) {
        return Math.max(0, Math.min(2, s));
    }

    /** Progress of row index at time t (ms since start), eased, 0..1. */
    static float progress(int style, int speed, int index, long t) {
        long start = index * stagger(style, speed);
        float x = (t - start) / (float) duration(style, speed);
        if (x <= 0f) return 0f;
        if (x >= 1f) return 1f;
        float inv = 1f - x;
        return 1f - inv * inv * inv;   // cubic decelerate, never passes 1
    }

    /** Total length for n rows, ms. */
    static long total(int style, int speed, int n) {
        return Math.max(0, n - 1) * stagger(style, speed) + duration(style, speed);
    }

    static void apply(View v, int style, int index, float p) {
        if (p >= 1f || style == NONE) {
            reset(v);
            return;
        }
        float w = v.getWidth(), h = visualHeight(v);
        float d = v.getResources().getDisplayMetrics().density;
        float q = 1f - p;
        Matrix m = new Matrix();
        float a = p;
        switch (style) {
            case CASCADE:
                m.setTranslate(0f, -28f * d * q);
                break;
            case FADE_SCALE: {
                float s = 0.86f + 0.14f * p;
                m.setScale(s, s, w / 2f, h / 2f);
                break;
            }
            case TILT: {
                synchronized (CAMERA) {
                    CAMERA.save();
                    CAMERA.setLocation(0f, 0f, -16f);
                    CAMERA.rotateX(-75f * q);
                    CAMERA.getMatrix(m);
                    CAMERA.restore();
                }
                m.preTranslate(-w / 2f, 0f);
                m.postTranslate(w / 2f, 0f);
                a = Math.min(1f, p * 1.6f);
                break;
            }
            case DROP:
                m.setTranslate(0f, -(h * 0.6f + 48f * d) * q);
                a = Math.min(1f, p * 2f);
                break;
            case WEAVE: {
                float dir = (index % 2 == 0) ? -1f : 1f;
                m.setTranslate(dir * 56f * d * q, 0f);
                break;
            }
            default:
                break;
        }
        v.setAnimationMatrix(m);
        v.setTransitionAlpha(a);
    }

    private static final java.util.Map<Class<?>, java.lang.reflect.Method> ACTUAL = new java.util.HashMap<>();

    /**
     * Notification rows (ExpandableView) are laid out at their largest size and clipped to
     * getActualHeight(); use that, so a short card doesn't fly in from far away.
     */
    static float visualHeight(View v) {
        Class<?> c = v.getClass();
        java.lang.reflect.Method m;
        synchronized (ACTUAL) {
            if (!ACTUAL.containsKey(c)) {
                java.lang.reflect.Method found = null;
                for (Class<?> k = c; k != null && k != View.class && found == null; k = k.getSuperclass()) {
                    try {
                        found = k.getDeclaredMethod("getActualHeight");
                        found.setAccessible(true);
                    } catch (Throwable ignored) {
                    }
                }
                ACTUAL.put(c, found);
            }
            m = ACTUAL.get(c);
        }
        if (m != null) {
            try {
                int a = (Integer) m.invoke(v);
                if (a > 0) return a;
            } catch (Throwable ignored) {
            }
        }
        return v.getHeight();
    }

    static void reset(View v) {
        if (v.getAnimationMatrix() != null) v.setAnimationMatrix(null);
        if (v.getTransitionAlpha() != 1f) v.setTransitionAlpha(1f);
    }
}
