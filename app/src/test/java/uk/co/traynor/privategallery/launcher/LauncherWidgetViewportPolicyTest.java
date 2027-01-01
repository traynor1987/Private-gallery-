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
    @Test public void captionCannotSqueezeOrCoverCenteredNativeControls() {
        // At the preferred 4x1 footprint the full native viewport takes priority.
        eq(0, LauncherWidgetViewportPolicy.topCaptionFits(336, 96, 336, 96, 24) ? 1 : 0);
        eq(0, LauncherWidgetViewportPolicy.topCaptionFits(320, 80, 336, 96, 24) ? 1 : 0);
        eq(0, LauncherWidgetViewportPolicy.topCaptionFits(260, 96, 336, 96, 24) ? 1 : 0);
        // Only real unused space may show the supplemental title.
        eq(1, LauncherWidgetViewportPolicy.topCaptionFits(336, 144, 336, 96, 24) ? 1 : 0);
        eq(0, LauncherWidgetViewportPolicy.topCaptionFits(336, 143, 336, 96, 24) ? 1 : 0);
        eq(1, LauncherWidgetViewportPolicy.topCaptionFits(200, 144, 400, 96, 24) ? 1 : 0);
        eq(0, LauncherWidgetViewportPolicy.topCaptionFits(0, 144, 400, 96, 24) ? 1 : 0);
        eq(0, LauncherWidgetViewportPolicy.topCaptionFits(336, 144, 336, 96, 0) ? 1 : 0);
    }
    @Test public void reservedCaptionUsesSeparateSpaceWithoutExcessiveControlScaling() {
        eq(1, LauncherWidgetViewportPolicy.reserveCaptionFits(336, 96, 336, 96, 96, 18, 48) ? 1 : 0);
        eq(1, LauncherWidgetViewportPolicy.reserveCaptionFits(260, 96, 336, 96, 96, 18, 48) ? 1 : 0);
        eq(1, LauncherWidgetViewportPolicy.reserveCaptionFits(320, 72, 336, 96, 96, 18, 48) ? 1 : 0);
        eq(0, LauncherWidgetViewportPolicy.reserveCaptionFits(320, 64, 336, 96, 96, 18, 48) ? 1 : 0);
        eq(0, LauncherWidgetViewportPolicy.reserveCaptionFits(336, 96, 336, 96, 96, 28, 48) ? 1 : 0);
        eq(0, LauncherWidgetViewportPolicy.reserveCaptionFits(0, 96, 336, 96, 96, 18, 48) ? 1 : 0);
    }
    @Test public void scaledOddDimensionsKeepRealEdgesWithinTheFootprint() {
        scale(-.5f, LauncherWidgetViewportPolicy.scaledCenterCorrection(319, 336, .95f));
        scale(.5f, LauncherWidgetViewportPolicy.scaledCenterCorrection(97, 96, .95f));
        scale(0f, LauncherWidgetViewportPolicy.scaledCenterCorrection(97, 96, 1f));
        for (int width = 257; width < 264; width++) for (int height = 71; height < 99; height++) {
            int childWidth = 336, childHeight = 96;
            float fit = LauncherWidgetViewportPolicy.fitScale(width, height, childWidth, childHeight);
            double left = (width - childWidth) / 2 + LauncherWidgetViewportPolicy.scaledCenterCorrection(width, childWidth, fit)
                    + (1d - fit) * childWidth / 2;
            double top = (height - childHeight) / 2 + LauncherWidgetViewportPolicy.scaledCenterCorrection(height, childHeight, fit)
                    + (1d - fit) * childHeight / 2;
            if (left < -.0001 || top < -.0001 || left + childWidth * (double)fit > width + .0001 ||
                    top + childHeight * (double)fit > height + .0001) throw new AssertionError("Scaled host clipped");
            checks++;
        }
    }
    public static void main(String[] args) {
        new LauncherWidgetViewportPolicyTest().declaredTargetRetainsProviderInitialViewportButCompactResizeDoesNot();
        new LauncherWidgetViewportPolicyTest().captionCannotSqueezeOrCoverCenteredNativeControls();
        new LauncherWidgetViewportPolicyTest().reservedCaptionUsesSeparateSpaceWithoutExcessiveControlScaling();
        new LauncherWidgetViewportPolicyTest().scaledOddDimensionsKeepRealEdgesWithinTheFootprint();
        System.out.println("PASS native widget geometry checks=" + checks);
    }
}


