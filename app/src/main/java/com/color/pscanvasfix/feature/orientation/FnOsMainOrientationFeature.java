package com.color.pscanvasfix.feature.orientation;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.graphics.Rect;

import com.color.pscanvasfix.compat.PsCanvasLog;
import com.color.pscanvasfix.runtime.HookCall;
import com.color.pscanvasfix.runtime.HookCallback;
import com.color.pscanvasfix.runtime.HookRegistry;
import com.color.pscanvasfix.runtime.HookRuntime;

/** Keeps the tablet orientation when fnOS requests portrait from its narrow main window. */
public final class FnOsMainOrientationFeature {
    public static final String PACKAGE_NAME = "com.trim.app";
    private static final String MAIN_ACTIVITY = "com.trim.app.MainActivity";
    private static final String HOOK_ID = "orientation.fnos.main_activity";
    private static final int TABLET_WIDTH_DP = 600;

    private FnOsMainOrientationFeature() {}

    public static void install(HookRuntime runtime) {
        HookRegistry registry = new HookRegistry();
        String method = "Activity.setRequestedOrientation";
        registry.declare(HOOK_ID, method);
        try {
            runtime.findAndHookMethod(HOOK_ID, Activity.class, "setRequestedOrientation",
                    int.class, new HookCallback() {
                        @Override
                        protected void beforeHookedMethod(HookCall call) {
                            Activity activity = (Activity) call.thisObject;
                            int request = (Integer) call.args[0];
                            if (!MAIN_ACTIVITY.equals(activity.getClass().getName())
                                    || request != ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) return;

                            int windowWidthDp = activity.getResources().getConfiguration().screenWidthDp;
                            Rect maximumBounds = activity.getWindowManager().getMaximumWindowMetrics().getBounds();
                            float density = activity.getResources().getDisplayMetrics().density;
                            float displayShortSideDp = Math.min(maximumBounds.width(), maximumBounds.height()) / density;
                            if (isNarrowTabletWindow(windowWidthDp, displayShortSideDp)) {
                                // WindowManager keeps this Activity's request when the canvas releases the task.
                                call.args[0] = ActivityInfo.SCREEN_ORIENTATION_USER;
                                PsCanvasLog.i("[FnOsMainOrientation] narrow main window=" + windowWidthDp
                                        + "dp on display=" + displayShortSideDp + "dp: portrait -> user");
                            }
                        }
                    });
            registry.markInstalled(HOOK_ID, method);
            PsCanvasLog.i("[FnOsMainOrientation] installed " + HOOK_ID);
        } catch (RuntimeException error) {
            registry.markFailed(HOOK_ID, method, error);
            PsCanvasLog.e("[FnOsMainOrientation] installation failed", error);
        }
    }

    static boolean isNarrowTabletWindow(int windowWidthDp, float displayShortSideDp) {
        return windowWidthDp > 0 && windowWidthDp < TABLET_WIDTH_DP
                && displayShortSideDp >= TABLET_WIDTH_DP;
    }
}
