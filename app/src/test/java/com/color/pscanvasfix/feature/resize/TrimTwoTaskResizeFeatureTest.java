package com.color.pscanvasfix.feature.resize;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class TrimTwoTaskResizeFeatureTest {
    @Test
    public void allowsMainAndPlayerInNormalTwoTaskCompatFullscreen() {
        assertTrue(allow("com.trim.app", "com.trim.app.MainActivity", 3, 2, 1, false, false));
        assertTrue(allow("com.trim.app", "com.trim.app.MainActivity", 3, 2, 2, false, false));
        assertFalse(allow("other.app", "com.trim.app.MainActivity", 3, 2, 2, false, false));
        assertFalse(allow("com.trim.app", "com.trim.app.SplashActivity", 3, 2, 2, false, false));
        assertTrue(allow("com.trim.app", "com.trim.nativevideo.modules.media.video.VideoActivity",
                3, 2, 2, false, false));
        assertTrue(allow("com.trim.app", "com.trim.nativevideo.modules.media.video.VideoActivity",
                2, 2, 2, false, false));
        assertFalse(allow(null, null, 3, 2, 2, false, false));
    }

    @Test
    public void leavesOtherModesAndTaskCountsToOem() {
        for (int mode : new int[]{0, 1, 2, 4, -1}) {
            assertFalse(allow("com.trim.app", "com.trim.app.MainActivity", mode, 2, 2, false, false));
        }
        for (int count : new int[]{0, 1, 3, 4}) {
            assertFalse(allow("com.trim.app", "com.trim.app.MainActivity", 3, count, 2, false, false));
        }
    }

    @Test
    public void preservesTrimMainWhileTheOldTaskStillReportsSplitScreenMode() {
        assertTrue(TrimTwoTaskResizeFeature.isTrimMainModeChange(
                1, "com.trim.app", "com.trim.app.SplashActivity", 3));
        assertTrue(TrimTwoTaskResizeFeature.isTrimMainModeChange(
                1, "com.trim.app", "com.trim.app.MainActivity", 3));
        assertFalse(TrimTwoTaskResizeFeature.isTrimMainModeChange(
                1, "other.app", "com.trim.app.MainActivity", 3));
        assertFalse(TrimTwoTaskResizeFeature.isTrimMainModeChange(
                1, "com.trim.app", "com.trim.app.MainActivity", 1));
    }

    @Test
    public void preservesOnlyRectanglesFittingCurrentDisplayAndAxis() {
        assertTrue(TrimTwoTaskResizeFeature.fitsCurrentLayout(2, 3392, 2400, 1341, 2400, 2031, 2400));
        assertTrue(TrimTwoTaskResizeFeature.fitsCurrentLayout(1, 2400, 3392, 2400, 1840, 2400, 1532));
        assertFalse(TrimTwoTaskResizeFeature.fitsCurrentLayout(1, 2400, 3392, 1341, 2400, 2031, 2400));
        assertFalse(TrimTwoTaskResizeFeature.fitsCurrentLayout(2, 3392, 2400, 1341, 2000, 2031, 2400));
        assertFalse(TrimTwoTaskResizeFeature.fitsCurrentLayout(2, 3392, 2400, 2000, 2400, 2000, 2400));
        assertFalse(TrimTwoTaskResizeFeature.fitsCurrentLayout(2, 3392, 2400, 1000, 2400, 1000, 2400));
        assertFalse(TrimTwoTaskResizeFeature.fitsCurrentLayout(3, 3392, 2400, 1341, 2400, 2031, 2400));
    }

    @Test
    public void rejectsPanoramaTransitionsAndUnknownLayouts() {
        assertFalse(allow("com.trim.app", "com.trim.app.MainActivity", 3, 2, 2, true, false));
        assertFalse(allow("com.trim.app", "com.trim.app.MainActivity", 3, 2, 2, false, true));
        for (int layout : new int[]{-1, 0, 3, 4, 5, 6, 7}) {
            assertFalse(allow("com.trim.app", "com.trim.app.MainActivity", 3, 2, layout, false, false));
        }
    }

    private static boolean allow(String pkg, String cls, int mode, int count, int layout,
                                 boolean panorama, boolean transition) {
        return TrimTwoTaskResizeFeature.shouldAllow(pkg, cls, mode, count, layout, panorama, transition);
    }
}
