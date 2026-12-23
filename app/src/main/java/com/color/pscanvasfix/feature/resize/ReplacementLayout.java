package com.color.pscanvasfix.feature.resize;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.graphics.Rect;

import com.color.pscanvasfix.compat.PsCanvasLog;
import com.color.pscanvasfix.hook.PsCanvasSymbols.TwoTaskResizeMethods;
import com.color.pscanvasfix.runtime.HookCall;
import com.color.pscanvasfix.runtime.HookCallback;
import com.color.pscanvasfix.runtime.HookRegistry;
import com.color.pscanvasfix.runtime.HookRuntime;
import com.color.pscanvasfix.runtime.PackageLoadContext;
import com.color.pscanvasfix.runtime.ReflectionAccess;

import java.util.List;

/** Preserve the two slot rectangles through both preview and actual task replacement. */
final class ReplacementLayout {
    private static final String ANIMATE = "resize.replace.animate";
    private static final String PREPARE = "resize.replace.prepare";
    private static final String UPDATE = "resize.replace.update";
    private static final List<String> IDS = List.of(ANIMATE, PREPARE, UPDATE);

    private record Preview(Object container, Rect[] rects) {}

    static void declare(HookRegistry registry) {
        registry.declare(ANIMATE, "capture adjusted slots for the duration of replacement animation setup");
        registry.declare(PREPARE, "restore slots before OEM preview bounds calculation");
        registry.declare(UPDATE, "use OEM retain-bounds branch for adjusted pairs");
    }

    static void install(PackageLoadContext context, HookRuntime runtime, HookRegistry registry,
                        ReflectionAccess access, TwoTaskResizeMethods methods, String panoramaActive) {
        if (methods == null || methods.orientation() == null || methods.replacement() == null
                || panoramaActive == null) {
            for (String id : IDS) registry.markSkipped(id, "replacement unavailable or sizing disabled");
            return;
        }
        var targets = methods.replacement();
        ThreadLocal<Preview> preview = new ThreadLocal<>();
        HookRuntime.Group group = runtime.beginGroup("two_task_replacement");
        try {
            runtime.findAndHookMethod(ANIMATE, targets.animator(), context.classLoader,
                    targets.animate(), targets.container(), Intent.class, int.class, int.class, int.class,
                    new HookCallback() {
                        @Override
                        protected void beforeHookedMethod(HookCall call) {
                            call.setObjectExtra(ANIMATE, preview.get());
                            preview.remove();
                            Object view = call.args[0];
                            Rect[] pair = TrimTwoTaskResizeFeature.adjustedPair(access, methods, view, panoramaActive);
                            PsCanvasLog.d("[ReplacementLayout] adjusted preview=" + (pair != null));
                            if (pair != null) preview.set(new Preview(view, pair));
                        }

                        @Override
                        protected void afterHookedMethod(HookCall call) {
                            if (call.getObjectExtra(ANIMATE) instanceof Preview previous) preview.set(previous);
                            else preview.remove();
                        }
                    });
            runtime.findAndHookMethod(PREPARE, targets.utility(), context.classLoader,
                    targets.prepare(), Context.class, List.class, int.class, int.class, int.class,
                    boolean.class, Bundle.class, new HookCallback() {
                        @Override
                        protected void beforeHookedMethod(HookCall call) {
                            Preview current = preview.get();
                            if (current == null || !(call.args[6] instanceof Bundle extras)
                                    || !extras.getBoolean("KEY_REPLACE_ANIMATION")
                                    || !(call.args[1] instanceof List<?> tasks) || tasks.size() != 2) return;
                            int slot = (Integer) call.args[2];
                            if (slot < 0 || slot > 1) return;
                            Object adapter = access.callMethod(current.container(), "getAdapter");
                            if (access.callMethod(adapter, "getItem", 1 - slot) != tasks.get(1 - slot)) return;
                            preview.remove();
                            PsCanvasLog.d("[ReplacementLayout] preview slot=" + slot);
                            // The preview shares the unchanged task with the live adapter. OEM
                            // clears both custom rects before this call, including that shared one.
                            for (int i = 0; i < 2; i++) {
                                access.callMethod(tasks.get(i), targets.setRect(), current.rects()[i]);
                                access.callMethod(tasks.get(i), targets.enableRect(), true);
                            }
                        }
                    });
            runtime.findAndHookMethod(UPDATE, targets.activity(), context.classLoader, targets.update(),
                    int.class, Intent.class, int.class, int.class, boolean.class, new HookCallback() {
                        @Override
                        protected void beforeHookedMethod(HookCall call) {
                            int slot = (Integer) call.args[3];
                            if ((Boolean) call.args[4] || slot < 0 || slot > 1) return;
                            Object view = access.getObjectField(call.thisObject, targets.containerField());
                            Rect[] pair = TrimTwoTaskResizeFeature.adjustedPair(access, methods, view, panoramaActive);
                            if (pair == null) return;
                            call.args[4] = true;
                            PsCanvasLog.i("[ReplacementLayout] retain slot=" + slot + " rect=" + pair[slot]);
                        }
                    });
            if (!runtime.commitGroup(group)) {
                for (String id : IDS) registry.markRolledBack(id, "replacement registration rejected", null);
                return;
            }
            registry.markInstalled(ANIMATE, targets.animator() + "." + targets.animate());
            registry.markInstalled(PREPARE, targets.utility() + "." + targets.prepare());
            registry.markInstalled(UPDATE, targets.activity() + "." + targets.update());
        } catch (Throwable error) {
            if (!group.isClosed()) runtime.rollbackGroup(group);
            for (String id : IDS) registry.markRolledBack(id, "replacement registration failed", error);
            PsCanvasLog.e("[ReplacementLayout] installation failed", error);
        }
    }
}
