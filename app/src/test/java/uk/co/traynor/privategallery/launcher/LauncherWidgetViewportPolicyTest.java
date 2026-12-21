package uk.co.traynor.privategallery.launcher;

import org.junit.Test;

public class LauncherWidgetViewportPolicyTest {
    private static int checks;
    static void eq(int expected, int actual) { checks++; if (expected != actual) throw new AssertionError(expected + " != " + actual); }
    static void scale(float expected, float actual) { checks++; if (Math.abs(expected - actual) > .00001f) throw new AssertionError(expected + " != " + actual); }

    @Test public void declaredTargetRetainsProviderInitialViewportButCompactResizeDoesNot() {
        eq(336, LauncherWidgetViewportPolicy.hostDimension(260, 320, 120, 500, 4, 4, 16));
        eq(260, LauncherWidgetViewportPolicy.hostDimension(260, 320, 120, 500, 4, 3, 16));
        eq(136, LauncherWidgetViewportPolicy.hostDimension(100, 320, 120, 500, 4, 2, 16));
        eq(96, LauncherWidgetViewportPolicy.hostDimension(72, 80, 48, 160, 1, 1, 16));
        eq(516, LauncherWidgetViewportPolicy.hostDimension(900, 320, 120, 500, 4, 4, 16));
        eq(266, LauncherWidgetViewportPolicy.hostDimension(200, 320, 120, 250, 4, 4, 16));
        eq(260, LauncherWidgetViewportPolicy.hostDimension(260, 320, 120, 500, 0, 4, 16));
        eq(260, LauncherWidgetViewportPolicy.hostDimension(260, 320, 120, 500, 4, 0, 16));
        eq(256, LauncherWidgetViewportPolicy.hostDimension(256, 320, 120, null, 4, 2, 16));
        eq(64, LauncherWidgetViewportPolicy.hostDimension(200, 48, 48, 48, 1, 1, 16));
        scale(260f / 336f, LauncherWidgetViewportPolicy.fitScale(260, 96, 336, 96));
        scale(.75f, LauncherWidgetViewportPolicy.fitScale(500, 72, 336, 96));
        scale(1f, LauncherWidgetViewportPolicy.fitScale(500, 100, 336, 96));
        scale(0f, LauncherWidgetViewportPolicy.fitScale(0, 100, 336, 96));
        for (int available=1; available<=1000; available++) {
            eq(Math.max(136, Math.min(516, available)), LauncherWidgetViewportPolicy.hostDimension(available, 320, 120, 500, 4, 2, 16));
            eq(Math.max(336, Math.min(516, available)), LauncherWidgetViewportPolicy.hostDimension(available, 320, 120, 500, 4, 4, 16));
        }
    }
    public static void main(String[] args) {
        new LauncherWidgetViewportPolicyTest().declaredTargetRetainsProviderInitialViewportButCompactResizeDoesNot();
        System.out.println("PASS native widget geometry checks=" + checks);
    }
}
