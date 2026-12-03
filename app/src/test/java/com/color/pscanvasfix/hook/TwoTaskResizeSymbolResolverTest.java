package com.color.pscanvasfix.hook;

import com.color.pscanvasfix.hook.DexClassScanner.DexClass;
import com.color.pscanvasfix.hook.DexClassScanner.DexField;
import com.color.pscanvasfix.hook.DexClassScanner.DexMethod;
import com.color.pscanvasfix.hook.PsCanvasSymbols.Role;

import org.junit.Test;
import java.io.File;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertEquals;

public final class TwoTaskResizeSymbolResolverTest {
    private static final String CONTAINER = "com.oplus.pscanvas.canvasmode.canvas.view.ContainerView";

    @Test
    public void resolvesActualDevicePageChangeWithoutNameGuessing() {
        String apk = System.getProperty("pscanvas.device.apk", "");
        org.junit.Assume.assumeTrue(!apk.isEmpty());
        var methods = PsCanvasSymbolResolver.resolve(DexClassScanner.scanApk(new File(apk)))
                .role(Role.TWO_TASK_RESIZE_COMPAT).twoTaskResizeMethods;
        assertNotNull(methods);
        assertNotNull(methods.orientation());
        assertEquals("j0", methods.orientation().animateChange());
        assertEquals("Y", methods.orientation().notifyLayout());
        assertEquals(KnownSymbolHints.CONTROLLER, methods.orientation().controllerClass());
        assertEquals("h", methods.orientation().dropUnsupportedRect());
    }

    @Test
    public void ambiguousPageChangeSkipsOnlyPreservation() {
        List<DexClass> classes = fixture();
        DexClass task = classes.get(1);
        task.methods.add(method(KnownSymbolHints.TWO_TASK_CUSTOM_RECT_ENABLED, "Z"));
        task.methods.add(method(KnownSymbolHints.TWO_TASK_CUSTOM_RECT, "Landroid/graphics/Rect;"));
        classes.get(3).methods.add(method("getWindowMetricsBounds", "Landroid/graphics/Rect;"));
        DexClass controller = new DexClass(KnownSymbolHints.CONTROLLER);
        controller.fields.add(new DexField("container", descriptor(CONTAINER)));
        controller.methods.add(method(KnownSymbolHints.TWO_TASK_DROP_UNSUPPORTED_RECT, "V", descriptor(task.name)));
        classes.add(controller);
        DexClass view = new DexClass("com.oplus.pscanvas.canvasmode.canvas.view.EmbeddedViewDecor");
        view.methods.add(method("getTaskData", descriptor(task.name)));
        view.methods.add(method("animate", "Z", descriptor(CONTAINER), descriptor(task.name),
                "Landroid/graphics/Rect;", "Z"));
        view.methods.add(method("notify", "V", descriptor(CONTAINER), descriptor(task.name),
                "Landroid/graphics/Rect;", "Z", "Z"));
        classes.add(view);
        assertNotNull(resolve(classes).role(Role.TWO_TASK_RESIZE_COMPAT).twoTaskResizeMethods.orientation());
        view.methods.add(method("ambiguous", "Z", descriptor(CONTAINER), descriptor(task.name),
                "Landroid/graphics/Rect;", "Z"));
        var symbol = resolve(classes).role(Role.TWO_TASK_RESIZE_COMPAT);
        assertTrue(symbol.available());
        assertNull(symbol.twoTaskResizeMethods.orientation());
        view.methods.removeIf(method -> method.name.equals("ambiguous"));
        controller.fields.add(new DexField("secondContainer", descriptor(CONTAINER)));
        symbol = resolve(classes).role(Role.TWO_TASK_RESIZE_COMPAT);
        assertTrue(symbol.available());
        assertNull(symbol.twoTaskResizeMethods.orientation());
        controller.fields.removeIf(field -> field.name.equals("secondContainer"));
        controller.methods.clear();
        symbol = resolve(classes).role(Role.TWO_TASK_RESIZE_COMPAT);
        assertTrue(symbol.available());
        assertNull(symbol.twoTaskResizeMethods.orientation());
    }

    @Test
    public void requiresCompleteEligibilityAndStateContract() {
        List<DexClass> fixture = fixture();
        assertTrue(resolve(fixture).role(Role.TWO_TASK_RESIZE_COMPAT).available());
        fixture.get(2).methods.removeIf(method -> method.name.equals("getItem"));
        fixture.get(2).methods.add(method("getItem", "Ljava/lang/Object;", "I"));
        assertTrue(resolve(fixture).role(Role.TWO_TASK_RESIZE_COMPAT).available());
        fixture.get(1).methods.clear();
        assertFalse(resolve(fixture).role(Role.TWO_TASK_RESIZE_COMPAT).available());
    }

    @Test
    public void ambiguousComponentOrContainerFailsClosed() {
        List<DexClass> fixture = fixture();
        fixture.get(1).fields.add(new DexField("second", "Landroid/content/ComponentName;"));
        assertFalse(resolve(fixture).role(Role.TWO_TASK_RESIZE_COMPAT).available());
        fixture = fixture();
        fixture.get(0).fields.add(new DexField("second", descriptor(CONTAINER)));
        assertFalse(resolve(fixture).role(Role.TWO_TASK_RESIZE_COMPAT).available());
    }

    @Test
    public void missingPanoramaOrAdapterItemContractFailsClosed() {
        List<DexClass> fixture = fixture();
        fixture.get(2).methods.removeIf(method -> method.name.equals("getItem"));
        assertFalse(resolve(fixture).role(Role.TWO_TASK_RESIZE_COMPAT).available());
        PsCanvasSymbols symbols = new PsCanvasSymbols();
        TwoTaskResizeSymbolResolver.resolveInto(symbols, fixture());
        assertFalse(symbols.role(Role.TWO_TASK_RESIZE_COMPAT).available());
    }

    private static PsCanvasSymbols resolve(List<DexClass> classes) {
        PsCanvasSymbols symbols = new PsCanvasSymbols();
        symbols.role(Role.PANORAMA_MANAGER).className = "fixture.Panorama";
        symbols.role(Role.PANORAMA_MANAGER).status = PsCanvasSymbols.Status.READY;
        TwoTaskResizeSymbolResolver.resolveInto(symbols, classes);
        return symbols;
    }

    private static List<DexClass> fixture() {
        DexClass spring = new DexClass(KnownSymbolHints.SPRING_CONTROLLER);
        spring.fields.add(new DexField("container", descriptor(CONTAINER)));
        spring.methods.add(method(KnownSymbolHints.TWO_TASK_RESIZE_ELIGIBLE, "Z",
                descriptor(KnownSymbolHints.TWO_TASK_RESIZE_TASK)));
        DexClass task = new DexClass(KnownSymbolHints.TWO_TASK_RESIZE_TASK);
        task.fields.add(new DexField("component", "Landroid/content/ComponentName;"));
        task.methods.add(method(KnownSymbolHints.TWO_TASK_RESIZE_MODE, "I"));
        DexClass adapter = new DexClass(KnownSymbolHints.RESIZE_FOCUS_ADAPTER);
        adapter.methods.add(method(KnownSymbolHints.TWO_TASK_RESIZE_LAYOUT, "I"));
        adapter.methods.add(method("getCount", "I"));
        adapter.methods.add(method("getItem", descriptor(task.name), "I"));
        DexClass container = new DexClass(CONTAINER);
        container.methods.add(method("getAdapter", descriptor(adapter.name)));
        container.methods.add(method("getPanoramaModeManager", descriptor("fixture.Panorama")));
        return new ArrayList<>(List.of(spring, task, adapter, container));
    }

    private static DexMethod method(String name, String result, String... params) {
        return new DexMethod(name, result, Arrays.asList(params));
    }

    private static String descriptor(String name) {
        return "L" + name.replace('.', '/') + ";";
    }
}
