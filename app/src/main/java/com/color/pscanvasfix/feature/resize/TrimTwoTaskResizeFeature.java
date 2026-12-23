package com.color.pscanvasfix.feature.resize;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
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

import java.util.List;

/** Extends OEM two-pane resizing to eligible compatibility-mode tasks. */
public final class TrimTwoTaskResizeFeature {
    public static final String HOOK_ELIGIBILITY = "resize.trim_two_task.eligibility";
    public static final String HOOK_PAGE_CHANGE = "resize.trim_two_task.page_change";
    public static final String HOOK_TASK_INFO = "resize.trim_two_task.task_info";
    public static final String HOOK_RESTORE_SCOPE = "resize.trim_two_task.restore_scope";
    public static final String HOOK_RESTORE_ELIGIBILITY = "resize.trim_two_task.restore_eligibility";
    private static final String PREVIOUS_RESTORE_PAIR = "trim_two_task.previous_restore_pair";

    private TrimTwoTaskResizeFeature() {}

    public static void declareHooks(HookRegistry registry) {
        ReplacementLayout.declare(registry);
        registry.declare(HOOK_ELIGIBILITY,
                "two-task resize eligibility; after; compatible embedded tasks");
        registry.declare(HOOK_PAGE_CHANGE,
                "before page-change animation; retain adjusted pair via OEM notifyLayout");
        registry.declare(HOOK_TASK_INFO, "before unsupported-rect cleanup; preserve valid adjusted pair");
        registry.declare(HOOK_RESTORE_SCOPE, "scope the OEM ratio application to a saved two-task launch");
        registry.declare(HOOK_RESTORE_ELIGIBILITY, "allow compat tasks during saved-ratio application");
    }

    public static void install(PackageLoadContext context, HookRuntime runtime,
                               HookRegistry registry, ReflectionAccess access,
                               RoleSymbol symbols, boolean enabled, String panoramaActive) {
        ReplacementLayout.install(context, runtime, registry, access,
                enabled && symbols != null && symbols.available() ? symbols.twoTaskResizeMethods : null,
                panoramaActive);
        installRestore(context, runtime, registry, access,
                enabled && symbols != null && symbols.available() ? symbols.twoTaskResizeMethods : null);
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
                                ComponentName top = taskComponent(access, methods, task);
                                if (top == null) return;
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
                                int layout = (Integer) access.callMethod(adapter, methods.adapterLayout());
                                if (normalPair(count, layout, (Boolean) active, SplitPolicyCompat.inTransition())
                                        && isCompatibleTask(access, methods, task, top)) {
                                    call.setResult(true);
                                    PsCanvasLog.i("[TrimTwoTaskResize] allowed " + top.flattenToShortString()
                                            + " layout=" + layout);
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

    private static void installRestore(PackageLoadContext context, HookRuntime runtime,
                                       HookRegistry registry, ReflectionAccess access,
                                       TwoTaskResizeMethods methods) {
        if (methods == null || methods.restore() == null) {
            registry.markSkipped(HOOK_RESTORE_SCOPE, "saved-ratio compatibility unavailable or disabled");
            registry.markSkipped(HOOK_RESTORE_ELIGIBILITY, "saved-ratio compatibility unavailable or disabled");
            return;
        }
        var restore = methods.restore();
        ThreadLocal<List<?>> currentPair = new ThreadLocal<>();
        HookRuntime.Group group = runtime.beginGroup("trim_two_task_saved_ratio");
        try {
            runtime.findAndHookMethod(HOOK_RESTORE_SCOPE, restore.controllerClass(), context.classLoader,
                    restore.applyRatio(), List.class, float.class, int.class, new HookCallback() {
                        @Override
                        protected void beforeHookedMethod(HookCall call) {
                            call.setObjectExtra(PREVIOUS_RESTORE_PAIR, currentPair.get());
                            currentPair.remove();
                            int orientation = (Integer) call.args[2];
                            if (call.args[0] instanceof List<?> pair && pair.size() == 2
                                    && !SplitPolicyCompat.inTransition()) {
                                float ratio = (Float) call.args[1];
                                if (ratio == 0.0f && orientation >= 0 && orientation <= 2
                                        && needsInitialRatio(access, methods, pair)) {
                                    // A full-width compat rectangle otherwise starts outside the normal
                                    // two-pane drag corridor even when the visible pieces look equal.
                                    call.args[1] = 0.5f;
                                } else if (!normalPair(pair.size(), orientation, false, false)
                                        || !SavedSplitLayoutFeature.isRestoringRatio(ratio, orientation)) {
                                    return;
                                }
                                currentPair.set(pair);
                            }
                        }

                        @Override
                        protected void afterHookedMethod(HookCall call) {
                            currentPair.remove();
                            if (call.getObjectExtra(PREVIOUS_RESTORE_PAIR) instanceof List<?> previousPair) {
                                currentPair.set(previousPair);
                            }
                        }
                    });
            runtime.findAndHookMethod(HOOK_RESTORE_ELIGIBILITY, restore.utilityClass(), context.classLoader,
                    restore.ratioDisabled(), Context.class, methods.taskClass(), int.class, new HookCallback() {
                        @Override
                        protected void afterHookedMethod(HookCall call) {
                            List<?> pair = currentPair.get();
                            Object task = call.args[1];
                            if (pair == null || task == null || (task != pair.get(0) && task != pair.get(1))
                                    || call.hasThrowable() || !Boolean.TRUE.equals(call.getResult())) return;
                            Object launch = access.callMethod(task, restore.taskIntent());
                            if (!(launch instanceof Intent intent)) return;
                            ComponentName component = intent.getComponent();
                            if (component != null && isCompatibleTask(access, methods, task, component)) {
                                call.setResult(false);
                                PsCanvasLog.i("[TrimTwoTaskResize] allowed initial split ratio for " + component);
                            }
                        }
                    });
            if (!runtime.commitGroup(group)) {
                registry.markRolledBack(HOOK_RESTORE_SCOPE, "saved-ratio registration rejected", null);
                registry.markRolledBack(HOOK_RESTORE_ELIGIBILITY, "saved-ratio registration rejected", null);
                return;
            }
            registry.markInstalled(HOOK_RESTORE_SCOPE, restore.controllerClass() + "." + restore.applyRatio());
            registry.markInstalled(HOOK_RESTORE_ELIGIBILITY, restore.utilityClass() + "." + restore.ratioDisabled());
        } catch (Throwable error) {
            if (!group.isClosed()) runtime.rollbackGroup(group);
            registry.markRolledBack(HOOK_RESTORE_SCOPE, "saved-ratio registration failed", error);
            registry.markRolledBack(HOOK_RESTORE_ELIGIBILITY, "saved-ratio registration failed", error);
            PsCanvasLog.e("[TrimTwoTaskResize] saved-ratio installation failed", error);
        }
    }

    private static boolean needsInitialRatio(ReflectionAccess access, TwoTaskResizeMethods methods,
                                             List<?> pair) {
        String usesMaxRect = methods.restore().usesMaxRect();
        if (usesMaxRect == null) return false;
        boolean compatible = false;
        for (Object task : pair) {
            if (task == null || !Boolean.FALSE.equals(access.callMethod(task, usesMaxRect))) return false;
            ComponentName component = taskComponent(access, methods, task);
            compatible |= component != null && isCompatibleTask(access, methods, task, component);
        }
        return compatible;
    }

    private static boolean isCompatibleTask(ReflectionAccess access, TwoTaskResizeMethods methods,
                                            Object task, ComponentName component) {
        int mode = (Integer) access.callMethod(task, methods.resizeMode());
        String packageName = component.getPackageName();
        String className = component.getClassName();
        if (isSupportedScreen(packageName, className) && compatResizeMode(className, mode)
                || mode == 3 && "com.trim.app".equals(packageName)
                && "com.trim.app.SplashActivity".equals(className)) return true;
        if (mode != 3 || methods.taskIsGame() == null || methods.taskRequestedOrientation() == null
                || !Boolean.FALSE.equals(access.callMethod(task, methods.taskIsGame()))) return false;
        int requestedOrientation = (Integer) access.callMethod(task, methods.taskRequestedOrientation());
        return allowsCompatFullscreen(packageName, requestedOrientation);
    }

    private static ComponentName taskComponent(ReflectionAccess access, TwoTaskResizeMethods methods,
                                               Object task) {
        Object top = access.getObjectField(task, methods.componentField());
        if (top instanceof ComponentName component) return component;
        if (methods.restore() == null) return null;
        Object launch = access.callMethod(task, methods.restore().taskIntent());
        return launch instanceof Intent intent ? intent.getComponent() : null;
    }

    static boolean allowsCompatFullscreen(String packageName, int orientation) {
        return !"com.oplus.wpslauncher".equals(packageName)
                && orientation != ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                && orientation != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                && orientation != ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                && orientation != ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE;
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
                                Object container = access.getObjectField(call.thisObject,
                                        orientation.controllerContainerField());
                                Rect retained = adjustedPairRect(access, methods, container, task,
                                        null, panoramaActive);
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
                                Rect retained = adjustedPairRect(access, methods, container, task,
                                        call.args[1], panoramaActive);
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
                                          Object container, Object task, Object incoming,
                                          String panoramaActive) {
        if (container == null || task == null) return null;
        ComponentName top = taskComponent(access, methods, task);
        if (top == null || (!isCompatibleTask(access, methods, task, top)
                && !isReturningToTrimMain(access, methods, task, top, incoming))) return null;
        Rect[] rects = adjustedPair(access, methods, container, panoramaActive);
        if (rects == null) return null;
        Object adapter = access.callMethod(container, "getAdapter");
        for (int index = 0; index < 2; index++) {
            if (access.callMethod(adapter, "getItem", index) == task) return rects[index];
        }
        return null;
    }

    static Rect[] adjustedPair(ReflectionAccess access, TwoTaskResizeMethods methods,
                               Object container, String panoramaActive) {
        if (container == null) return null;
        Object adapter = access.callMethod(container, "getAdapter");
        if (adapter == null) return null;
        int count = (Integer) access.callMethod(adapter, "getCount");
        if (count != 2) return null;
        int layout = (Integer) access.callMethod(adapter, methods.adapterLayout());
        Object panorama = access.callMethod(container, "getPanoramaModeManager");
        boolean active = (Boolean) access.callMethod(panorama, panoramaActive);
        if (!normalPair(count, layout, active, SplitPolicyCompat.inTransition())) return null;
        var orientation = methods.orientation();
        Rect[] pair = new Rect[2];
        for (int index = 0; index < 2; index++) {
            Object item = access.callMethod(adapter, "getItem", index);
            if (!Boolean.TRUE.equals(access.callMethod(item, orientation.hasCustomRect()))) return null;
            Object rect = access.callMethod(item, orientation.customRect());
            if (!(rect instanceof Rect) || ((Rect) rect).isEmpty()) return null;
            pair[index] = new Rect((Rect) rect);
        }
        Object window = access.callMethod(container, "getWindowMetricsBounds");
        if (!(window instanceof Rect)) return null;
        Rect screen = (Rect) window;
        return fitsCurrentLayout(layout, screen.width(), screen.height(),
                pair[0].width(), pair[0].height(), pair[1].width(), pair[1].height()) ? pair : null;
    }

    private static boolean isReturningToTrimMain(ReflectionAccess access, TwoTaskResizeMethods methods,
                                                  Object task, ComponentName top, Object incoming) {
        if (incoming == null || !"com.trim.app".equals(top.getPackageName())
                || !"com.trim.app.MainActivity".equals(top.getClassName())) return false;
        ComponentName next = taskComponent(access, methods, incoming);
        return next != null && isTrimMainModeChange(
                (Integer) access.callMethod(task, methods.resizeMode()),
                next.getPackageName(), next.getClassName(),
                (Integer) access.callMethod(incoming, methods.resizeMode()));
    }

    static boolean isTrimMainModeChange(int currentMode, String nextPackage, String nextClass,
                                        int nextMode) {
        // The top component changes before notifyLayout copies the new resize mode.
        return currentMode == 1 && nextMode == 3 && "com.trim.app".equals(nextPackage)
                && ("com.trim.app.MainActivity".equals(nextClass)
                        || "com.trim.app.SplashActivity".equals(nextClass));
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
