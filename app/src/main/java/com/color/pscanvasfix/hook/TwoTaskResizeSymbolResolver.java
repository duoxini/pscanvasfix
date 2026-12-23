package com.color.pscanvasfix.hook;

import com.color.pscanvasfix.hook.DexClassScanner.DexClass;
import com.color.pscanvasfix.hook.DexClassScanner.DexField;
import com.color.pscanvasfix.hook.DexClassScanner.DexMethod;
import com.color.pscanvasfix.hook.PsCanvasSymbols.Role;
import com.color.pscanvasfix.hook.PsCanvasSymbols.RoleSymbol;
import com.color.pscanvasfix.hook.PsCanvasSymbols.TwoTaskResizeMethods;
import com.color.pscanvasfix.hook.PsCanvasSymbols.TwoTaskOrientationMethods;
import com.color.pscanvasfix.hook.PsCanvasSymbols.TwoTaskRestoreMethods;
import com.color.pscanvasfix.hook.PsCanvasSymbols.TwoTaskDragSaveMethods;

import java.util.Arrays;
import java.util.List;

/** Resolves the OEM two-task eligibility boundary without changing TaskData modes. */
final class TwoTaskResizeSymbolResolver {
    private static final String CONTAINER =
            "com.oplus.pscanvas.canvasmode.canvas.view.ContainerView";
    private static final String EMBEDDED_VIEW =
            "com.oplus.pscanvas.canvasmode.canvas.view.EmbeddedViewDecor";

    private TwoTaskResizeSymbolResolver() {}

    static void resolveInto(PsCanvasSymbols out, List<DexClass> classes) {
        RoleSymbol symbol = out.role(Role.TWO_TASK_RESIZE_COMPAT);
        DexClass spring = find(classes, KnownSymbolHints.SPRING_CONTROLLER);
        DexClass task = find(classes, KnownSymbolHints.TWO_TASK_RESIZE_TASK);
        DexClass adapter = find(classes, KnownSymbolHints.RESIZE_FOCUS_ADAPTER);
        DexClass container = find(classes, CONTAINER);
        if (spring == null || task == null || adapter == null || container == null) {
            return;
        }
        String taskType = descriptor(task.name);
        String containerField = uniqueField(spring, descriptor(CONTAINER));
        String componentField = uniqueField(task, "Landroid/content/ComponentName;");
        boolean complete = containerField != null && componentField != null
                && has(spring, KnownSymbolHints.TWO_TASK_RESIZE_ELIGIBLE, "Z", taskType)
                && has(task, KnownSymbolHints.TWO_TASK_RESIZE_MODE, "I")
                && has(adapter, KnownSymbolHints.TWO_TASK_RESIZE_LAYOUT, "I")
                && has(adapter, "getCount", "I")
                && (has(adapter, "getItem", taskType, "I")
                        || has(adapter, "getItem", "Ljava/lang/Object;", "I"))
                && has(container, "getAdapter", descriptor(adapter.name))
                && has(container, "getPanoramaModeManager",
                        descriptor(out.role(Role.PANORAMA_MANAGER).className))
                && out.role(Role.PANORAMA_MANAGER).available();
        symbol.className = spring.name;
        symbol.source = PsCanvasSymbols.Source.KNOWN_SYMBOL;
        symbol.status = complete ? PsCanvasSymbols.Status.FALLBACK
                : PsCanvasSymbols.Status.AMBIGUOUS;
        symbol.score = complete ? 100 : 0;
        symbol.addCandidate(spring.name, symbol.score,
                List.of("two-task eligibility", "task mode", "unique container/component fields"));
        if (complete) {
            symbol.twoTaskResizeMethods = new TwoTaskResizeMethods(task.name,
                    KnownSymbolHints.TWO_TASK_RESIZE_ELIGIBLE, containerField, componentField,
                    KnownSymbolHints.TWO_TASK_RESIZE_MODE, KnownSymbolHints.TWO_TASK_RESIZE_LAYOUT,
                    resolveOrientation(classes, task), resolveRestore(classes, task),
                    resolveDragSave(classes, spring, container), resolveReplacement(classes, task),
                    has(task, KnownSymbolHints.TWO_TASK_IS_GAME, "Z")
                            ? KnownSymbolHints.TWO_TASK_IS_GAME : null,
                    has(task, KnownSymbolHints.TWO_TASK_REQUESTED_ORIENTATION, "I")
                            ? KnownSymbolHints.TWO_TASK_REQUESTED_ORIENTATION : null);
        }
    }

    private static PsCanvasSymbols.ReplacementMethods resolveReplacement(
            List<DexClass> classes, DexClass task) {
        DexClass activity = find(classes, KnownSymbolHints.CANVAS_PACKAGE + "ContainerActivity");
        String intent = "Landroid/content/Intent;";
        String view = descriptor(CONTAINER);
        if (activity == null || !has(task, KnownSymbolHints.TWO_TASK_ENABLE_RECT, "V", "Z")
                || !has(task, KnownSymbolHints.TWO_TASK_SET_RECT, "V", "Landroid/graphics/Rect;")) return null;
        String field = uniqueField(activity, view);
        String update = uniqueMethod(activity, "V", "I", intent, "I", "I", "Z");
        DexClass utility = find(classes, KnownSymbolHints.CANVAS_UTILITY);
        if (field == null || update == null || utility == null) return null;
        String prepare = KnownSymbolHints.TWO_TASK_PREPARE_REPLACEMENT;
        if (!has(utility, prepare, "Ljava/util/List;", "Landroid/content/Context;",
                "Ljava/util/List;", "I", "I", "I", "Z", "Landroid/os/Bundle;")) return null;
        PsCanvasSymbols.ReplacementMethods result = null;
        for (DexClass candidate : classes) {
            if (!candidate.name.startsWith(KnownSymbolHints.CANVAS_PACKAGE)) continue;
            String animate = uniqueMethod(candidate, "V", view, intent, "I", "I", "I");
            if (animate == null) continue;
            if (result != null) return null;
            result = new PsCanvasSymbols.ReplacementMethods(activity.name, field, update,
                    candidate.name, animate, CONTAINER, utility.name, prepare, KnownSymbolHints.TWO_TASK_ENABLE_RECT,
                    KnownSymbolHints.TWO_TASK_SET_RECT);
        }
        return result;
    }

    private static TwoTaskDragSaveMethods resolveDragSave(List<DexClass> classes, DexClass spring,
                                                         DexClass container) {
        String dragState = spring.name + "$c";
        if (find(classes, dragState) == null || !has(container, KnownSymbolHints.TWO_TASK_SAVE_SHORTCUT, "V")
                || !has(container, "getSplitRatio", "F")) return null;
        String release = uniqueMethod(spring, "V", "Landroid/view/MotionEvent;", "F", "F",
                "I", "I", "I", descriptor(dragState));
        return release == null ? null
                : new TwoTaskDragSaveMethods(dragState, release, KnownSymbolHints.TWO_TASK_SAVE_SHORTCUT);
    }

    private static TwoTaskRestoreMethods resolveRestore(List<DexClass> classes, DexClass task) {
        DexClass controller = find(classes, KnownSymbolHints.CONTROLLER);
        DexClass utility = find(classes, KnownSymbolHints.CANVAS_UTILITY);
        String taskIntent = uniqueMethod(task, "Landroid/content/Intent;");
        if (controller == null || utility == null || taskIntent == null
                || !has(controller, KnownSymbolHints.TWO_TASK_APPLY_SAVED_RATIO,
                        "V", "Ljava/util/List;", "F", "I")
                || !has(utility, KnownSymbolHints.TWO_TASK_SAVED_RATIO_DISABLED,
                        "Z", "Landroid/content/Context;", descriptor(task.name), "I")) return null;
        return new TwoTaskRestoreMethods(controller.name, KnownSymbolHints.TWO_TASK_APPLY_SAVED_RATIO,
                utility.name, KnownSymbolHints.TWO_TASK_SAVED_RATIO_DISABLED, taskIntent,
                has(task, KnownSymbolHints.TWO_TASK_USES_MAX_RECT, "Z")
                        ? KnownSymbolHints.TWO_TASK_USES_MAX_RECT : null);
    }

    private static TwoTaskOrientationMethods resolveOrientation(List<DexClass> classes, DexClass task) {
        DexClass view = find(classes, EMBEDDED_VIEW);
        DexClass controller = find(classes, KnownSymbolHints.CONTROLLER);
        DexClass container = find(classes, CONTAINER);
        if (view == null || controller == null || container == null) return null;
        String controllerContainer = uniqueField(controller, descriptor(CONTAINER));
        String rect = "Landroid/graphics/Rect;";
        String animate = uniqueMethod(view, "Z", descriptor(CONTAINER), descriptor(task.name), rect, "Z");
        String notify = uniqueMethod(view, "V", descriptor(CONTAINER), descriptor(task.name), rect, "Z", "Z");
        if (animate == null || notify == null || controllerContainer == null
                || !has(controller, KnownSymbolHints.TWO_TASK_DROP_UNSUPPORTED_RECT, "V", descriptor(task.name))
                || !has(container, "getWindowMetricsBounds", rect)
                || !has(view, "getTaskData", descriptor(task.name))
                || !has(task, KnownSymbolHints.TWO_TASK_CUSTOM_RECT_ENABLED, "Z")
                || !has(task, KnownSymbolHints.TWO_TASK_CUSTOM_RECT, rect)) return null;
        return new TwoTaskOrientationMethods(view.name, animate, notify,
                KnownSymbolHints.TWO_TASK_CUSTOM_RECT_ENABLED, KnownSymbolHints.TWO_TASK_CUSTOM_RECT,
                controller.name, controllerContainer, KnownSymbolHints.TWO_TASK_DROP_UNSUPPORTED_RECT);
    }

    private static String uniqueMethod(DexClass cls, String result, String... parameters) {
        String found = null;
        for (DexMethod method : cls.methods) {
            if (method.returnDescriptor.equals(result)
                    && method.paramDescriptors.equals(Arrays.asList(parameters))) {
                if (found != null) return null;
                found = method.name;
            }
        }
        return found;
    }

    private static String descriptor(String name) {
        return name == null ? "" : "L" + name.replace('.', '/') + ";";
    }

    private static DexClass find(List<DexClass> classes, String name) {
        DexClass result = null;
        for (DexClass cls : classes) {
            if (cls.name.equals(name)) {
                if (result != null) return null;
                result = cls;
            }
        }
        return result;
    }

    private static String uniqueField(DexClass cls, String type) {
        String result = null;
        for (DexField field : cls.fields) {
            if (field.typeDescriptor.equals(type)) {
                if (result != null && !result.equals(field.name)) return null;
                result = field.name;
            }
        }
        return result;
    }

    private static boolean has(DexClass cls, String name, String result, String... parameters) {
        int count = 0;
        for (DexMethod method : cls.methods) {
            if (method.name.equals(name) && method.returnDescriptor.equals(result)
                    && method.paramDescriptors.equals(Arrays.asList(parameters))) count++;
        }
        return count == 1;
    }
}
