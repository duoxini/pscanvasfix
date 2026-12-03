package com.color.pscanvasfix.feature.resize;

import android.content.ComponentName;
import android.graphics.Rect;

import com.color.pscanvasfix.compat.PsCanvasLog;
import com.color.pscanvasfix.compat.SplitPolicyCompat;
import com.color.pscanvasfix.hook.PsCanvasSymbols.RoleSymbol;
import com.color.pscanvasfix.hook.PsCanvasSymbols.TwoTaskResizeMethods;
import com.color.pscanvasfix.runtime.HookCall;
import com.color.pscanvasfix.runtime.HookCallback;
import com.color.pscanvasfix.runtime.HookRegistry;
import com.color.pscanvasfix.runtime.HookRuntime;
import com.color.pscanvasfix.runtime.PackageLoadContext;
import com.color.pscanvasfix.runtime.ReflectionAccess;

/** Keeps the fnOS main/player task on the OEM two-pane resize chain. */
public final class TrimTwoTaskResizeFeature {
    public static final String HOOK_ELIGIBILITY = "resize.trim_two_task.eligibility";
    public static final String HOOK_PAGE_CHANGE = "resize.trim_two_task.page_change";
    public static final String HOOK_TASK_INFO = "resize.trim_two_task.task_info";

    private TrimTwoTaskResizeFeature() {}

    public static void declareHooks(HookRegistry registry) {
        registry.declare(HOOK_ELIGIBILITY,
                "two-task resize eligibility; after; fnOS main/player compat modes only");
        registry.declare(HOOK_PAGE_CHANGE,
                "before page-change animation; retain adjusted pair via OEM notifyLayout");
        registry.declare(HOOK_TASK_INFO, "before unsupported-rect cleanup; preserve valid fnOS adjusted pair");
    }

    public static void install(PackageLoadContext context, HookRuntime runtime,
                               HookRegistry registry, ReflectionAccess access,
                               RoleSymbol symbols, boolean enabled, String panoramaActive) {
        if (!enabled || symbols == null || !symbols.available()
                || symbols.twoTaskResizeMethods == null || panoramaActive == null) {
            registry.markSkipped(HOOK_ELIGIBILITY,
                    enabled ? "two-task resize contract unavailable" : "adjustable sizing disabled");
            registry.markSkipped(HOOK_PAGE_CHANGE, "two-task resize contract unavailable or disabled");
            registry.markSkipped(HOOK_TASK_INFO, "two-task resize contract unavailable or disabled");
            return;
        }
        TwoTaskResizeMethods methods = symbols.twoTaskResizeMethods;
        try {
            runtime.findAndHookMethod(HOOK_ELIGIBILITY, symbols.className, context.classLoader,
                    methods.eligible(), methods.taskClass(), new HookCallback() {
                        @Override
                        protected void afterHookedMethod(HookCall call) {
                            if (call.hasThrowable() || !Boolean.FALSE.equals(call.getResult())) return;
                            try {
                                Object task = call.args[0];
                                if (task == null) return;
                                Object component = access.getObjectField(task, methods.componentField());
                                if (!(component instanceof ComponentName)) return;
                                ComponentName top = (ComponentName) component;
                                if (!isSupportedScreen(top.getPackageName(), top.getClassName())) return;
                                Object container = access.getObjectField(
                                        call.thisObject, methods.containerField());
                                if (container == null) return;
                                Object adapter = access.callMethod(container, "getAdapter");
                                if (adapter == null) return;
                                int count = (Integer) access.callMethod(adapter, "getCount");
                                if (count != 2) return;
                                if (access.callMethod(adapter, "getItem", 0) != task
                                        && access.callMethod(adapter, "getItem", 1) != task) return;
                                Object panorama = access.callMethod(container, "getPanoramaModeManager");
                                if (panorama == null) return;
                                Object active = access.callMethod(panorama, panoramaActive);
                                if (!(active instanceof Boolean)) return;
                                int mode = (Integer) access.callMethod(task, methods.resizeMode());
                                int layout = (Integer) access.callMethod(adapter, methods.adapterLayout());
                                if (shouldAllow(top.getPackageName(), top.getClassName(), mode,
                                        count, layout, (Boolean) active, SplitPolicyCompat.inTransition())) {
                                    call.setResult(true);
                                    PsCanvasLog.i("[TrimTwoTaskResize] allowed " + top.flattenToShortString()
                                            + " mode=" + mode + " layout=" + layout);
                                }
                            } catch (Throwable error) {
                                PsCanvasLog.e("[TrimTwoTaskResize] eligibility check failed", error);
                            }
                        }
                    });
            registry.markInstalled(HOOK_ELIGIBILITY, symbols.className + "." + methods.eligible());
        } catch (Throwable error) {
            registry.markFailed(HOOK_ELIGIBILITY, "two-task resize eligibility", error);
            PsCanvasLog.e("[TrimTwoTaskResize] installation failed", error);
        }
        installPageChange(context, runtime, registry, access, methods, panoramaActive);
        installTaskInfoGuard(context, runtime, registry, access, methods, panoramaActive);
    }

    private static void installTaskInfoGuard(PackageLoadContext context, HookRuntime runtime,
                                          HookRegistry registry, ReflectionAccess access,
                                          TwoTaskResizeMethods methods, String panoramaActive) {
        var orientation = methods.orientation();
        if (orientation == null) {
            registry.markSkipped(HOOK_TASK_INFO, "page-change contract unavailable");
            return;
        }
        try {
            runtime.findAndHookMethod(HOOK_TASK_INFO, orientation.controllerClass(), context.classLoader,
                    orientation.dropUnsupportedRect(), methods.taskClass(), new HookCallback() {
                        @Override
                        protected void beforeHookedMethod(HookCall call) {
                            try {
                                Object task = call.args[0];
                                if (task == null) return;
                                int mode = (Integer) access.callMethod(task, methods.resizeMode());
                                Object component = access.getObjectField(task, methods.componentField());
                                if (!(component instanceof ComponentName)
                                        || !compatResizeMode(((ComponentName) component).getClassName(), mode)) return;
                                Object container = access.getObjectField(call.thisObject,
                                        orientation.controllerContainerField());
                                Rect retained = adjustedPairRect(access, methods, container, task, panoramaActive);
                                if (retained == null) return;
                                // Drag eligibility already accepts this exact adjusted pair. The OEM
                                // task-info callback must not revoke it solely because mode is compat.
                                call.setResult(null);
                                PsCanvasLog.i("[TrimTwoTaskResize] kept task-info pair rect=" + retained);
                            } catch (Throwable error) {
                                PsCanvasLog.e("[TrimTwoTaskResize] task-info guard failed", error);
                            }
                        }
                    });
            registry.markInstalled(HOOK_TASK_INFO, orientation.controllerClass() + "." + orientation.dropUnsupportedRect());
        } catch (Throwable error) {
            registry.markFailed(HOOK_TASK_INFO, "retain adjusted task-info pair", error);
        }
    }

    private static void installPageChange(PackageLoadContext context, HookRuntime runtime,
                                         HookRegistry registry, ReflectionAccess access,
                                         TwoTaskResizeMethods methods, String panoramaActive) {
        var orientation = methods.orientation();
        if (orientation == null) {
            registry.markSkipped(HOOK_PAGE_CHANGE, "page-change contract unavailable");
            return;
        }
        try {
            runtime.findAndHookMethod(HOOK_PAGE_CHANGE, orientation.viewClass(), context.classLoader,
                    orientation.animateChange(),
                    "com.oplus.pscanvas.canvasmode.canvas.view.ContainerView", methods.taskClass(),
                    Rect.class, boolean.class, new HookCallback() {
                        @Override
                        protected void beforeHookedMethod(HookCall call) {
                            try {
                                Object task = access.callMethod(call.thisObject, "getTaskData");
                                Object container = call.args[0];
                                Rect retained = adjustedPairRect(access, methods, container, task, panoramaActive);
                                if (retained == null) return;
                                // The animation path clears both stepless rectangles. Its ordinary
                                // non-animation path updates classification and commits the retained
                                // TaskData rectangles without destroying the user's split ratio.
                                access.callMethod(call.thisObject, orientation.notifyLayout(),
                                        container, call.args[1], retained, false, false);
                                call.setResult(true);
                                PsCanvasLog.i("[TrimTwoTaskResize] retained page-change "
                                        + access.getObjectField(task, methods.componentField()) + " rect=" + retained);
                            } catch (Throwable error) {
                                PsCanvasLog.e("[TrimTwoTaskResize] page-change check failed", error);
                            }
                        }
                    });
            registry.markInstalled(HOOK_PAGE_CHANGE, orientation.viewClass() + "." + orientation.animateChange());
        } catch (Throwable error) {
            registry.markFailed(HOOK_PAGE_CHANGE, "retain page-change split", error);
            PsCanvasLog.e("[TrimTwoTaskResize] page-change installation failed", error);
        }
    }

    private static Rect adjustedPairRect(ReflectionAccess access, TwoTaskResizeMethods methods,
                                          Object container, Object task, String panoramaActive) {
        if (container == null || task == null) return null;
        Object component = access.getObjectField(task, methods.componentField());
        if (!(component instanceof ComponentName)) return null;
        ComponentName top = (ComponentName) component;
        if (!isSupportedScreen(top.getPackageName(), top.getClassName())) return null;
        Object adapter = access.callMethod(container, "getAdapter");
        int count = (Integer) access.callMethod(adapter, "getCount");
        if (count != 2) return null;
        int layout = (Integer) access.callMethod(adapter, methods.adapterLayout());
        Object panorama = access.callMethod(container, "getPanoramaModeManager");
        boolean active = (Boolean) access.callMethod(panorama, panoramaActive);
        if (!normalPair(count, layout, active, SplitPolicyCompat.inTransition())) return null;
        var orientation = methods.orientation();
        Rect[] pair = new Rect[2];
        Rect retained = null;
        for (int index = 0; index < 2; index++) {
            Object item = access.callMethod(adapter, "getItem", index);
            if (!Boolean.TRUE.equals(access.callMethod(item, orientation.hasCustomRect()))) return null;
            Object rect = access.callMethod(item, orientation.customRect());
            if (!(rect instanceof Rect) || ((Rect) rect).isEmpty()) return null;
            pair[index] = new Rect((Rect) rect);
            if (item == task) retained = pair[index];
        }
        Object window = access.callMethod(container, "getWindowMetricsBounds");
        if (!(window instanceof Rect)) return null;
        Rect screen = (Rect) window;
        return fitsCurrentLayout(layout, screen.width(), screen.height(),
                pair[0].width(), pair[0].height(), pair[1].width(), pair[1].height()) ? retained : null;
    }

    static boolean fitsCurrentLayout(int layout, int width, int height,
                                     int firstWidth, int firstHeight, int secondWidth, int secondHeight) {
        if (width <= 0 || height <= 0 || firstWidth <= 0 || firstHeight <= 0
                || secondWidth <= 0 || secondHeight <= 0) return false;
        if (layout == 2) {
            int gap = width - firstWidth - secondWidth;
            return Math.abs(firstHeight - height) <= 2 && Math.abs(secondHeight - height) <= 2
                    && gap >= 0 && gap <= Math.max(64, width / 20);
        }
        if (layout == 1) {
            int gap = height - firstHeight - secondHeight;
            return Math.abs(firstWidth - width) <= 2 && Math.abs(secondWidth - width) <= 2
                    && gap >= 0 && gap <= Math.max(64, height / 20);
        }
        return false;
    }

    static boolean isSupportedScreen(String packageName, String className) {
        return "com.trim.app".equals(packageName) && ("com.trim.app.MainActivity".equals(className)
                || "com.trim.nativevideo.modules.media.video.VideoActivity".equals(className));
    }

    static boolean normalPair(int count, int layout, boolean panorama, boolean transitioning) {
        return count == 2 && (layout == 1 || layout == 2) && !panorama && !transitioning;
    }

    static boolean shouldAllow(String packageName, String className, int resizeMode,
                               int taskCount, int layout, boolean panorama, boolean transitioning) {
        return isSupportedScreen(packageName, className) && compatResizeMode(className, resizeMode)
                && normalPair(taskCount, layout, panorama, transitioning);
    }

    private static boolean compatResizeMode(String className, int resizeMode) {
        return resizeMode == 3 || (resizeMode == 2
                && "com.trim.nativevideo.modules.media.video.VideoActivity".equals(className));
    }
}
