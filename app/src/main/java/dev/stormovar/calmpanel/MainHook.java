package dev.stormovar.calmpanel;

import android.view.View;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/** Entry point: only System UI's main process. */
public class MainHook implements IXposedHookLoadPackage {

    static final String TAG = "CalmPanel: ";
    /** Hook code version, shown in the app's status card to spot a System UI still running older code. */
    static final String VERSION = "0.2.2";

    @Override
    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) {
        if (!"com.android.systemui".equals(lpparam.packageName) || !"com.android.systemui".equals(lpparam.processName)) return;
        if (!lpparam.isFirstApplication) return;
        XposedBridge.log(TAG + "loaded into System UI");

        XposedHelpers.findAndHookMethod(android.app.Application.class, "onCreate", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (Bridge.context == null) Bridge.context = (android.app.Application) param.thisObject;
            }
        });

        try {
            ShadeSettle.install(lpparam.classLoader, lpparam.appInfo != null ? lpparam.appInfo.sourceDir : null);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "hooks failed: " + t);
        }

        try {
            ShadeStyle.hookExpansion(lpparam.classLoader);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "expansion hook failed: " + t);
        }

        // Shade window: pull-down styles, and (debug) per-frame view offsets while it opens.
        try {
            Class<?> wmg = XposedHelpers.findClass("android.view.WindowManagerGlobal", lpparam.classLoader);
            XposedBridge.hookAllMethods(wmg, "addView", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (param.getThrowable() != null || param.args.length < 2 || !(param.args[0] instanceof View)) return;
                        Object lp = param.args[1];
                        String title = lp instanceof android.view.WindowManager.LayoutParams
                                ? String.valueOf(((android.view.WindowManager.LayoutParams) lp).getTitle()) : "";
                        View v0 = (View) param.args[0];
                        if (Bridge.context == null) {
                            android.content.Context ac = v0.getContext().getApplicationContext();
                            Bridge.context = ac != null ? ac : v0.getContext();
                        }
                        ShadeStyle.noteWindow(title);
                        ShadeSettle.watchWindow((View) param.args[0], title);
                        ShadeStyle.watch((View) param.args[0], title);
                    } catch (Throwable t) {
                        XposedBridge.log(TAG + "addView hook: " + t);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + "could not hook addView: " + t);
        }
    }
}
