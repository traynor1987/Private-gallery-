package uk.co.traynor.privategallery.core.companion;

public final class CompanionOverlayPositionTest {
    @org.junit.Test public void restoresInteriorPositionAcrossResizing() { verify(); }

    private static void verify() {
        check(CompanionOverlayPosition.atFraction(0f, 480, 60, 8) == 8);
        check(CompanionOverlayPosition.atFraction(1f, 480, 60, 8) == 412);
        check(CompanionOverlayPosition.clamp(-500, 480, 60, 8) == 8);
        check(CompanionOverlayPosition.clamp(2000, 480, 60, 8) == 412);
        check(!CompanionOverlayPosition.nearerRight(190, 480, 60, 8));
        check(CompanionOverlayPosition.nearerRight(230, 480, 60, 8));
        float horizontal = CompanionOverlayPosition.fractionAt(157, 480, 60, 8);
        check(horizontal > 0f && horizontal < 1f);
        check(CompanionOverlayPosition.atFraction(horizontal, 480, 60, 8) == 157);
        int wider = CompanionOverlayPosition.atFraction(horizontal, 900, 60, 8);
        check(wider > 157 && wider < 832);
        check(CompanionOverlayPosition.atFraction(horizontal, 480, 60, 8) == 157);
        float vertical = CompanionOverlayPosition.fractionAt(311, 880, 60, 8);
        check(CompanionOverlayPosition.atFraction(vertical, 880, 60, 8) == 311);
        int restored = CompanionOverlayPosition.atFraction(vertical, 1600, 60, 8);
        check(restored > 311 && restored < 1532);
        check(CompanionOverlayPosition.atFraction(1f, 45, 60, 8) == 0);
        check(CompanionOverlayPosition.atFraction(.5f, 70, 60, 8) == 5);
        check(CompanionOverlayPosition.fractionAt(50, 10, 60, 8) == .5f);
        check(CompanionOverlayPosition.fraction(Float.NaN) == .5f);
        check(CompanionOverlayPosition.fraction(Float.POSITIVE_INFINITY) == .5f);
        check(CompanionOverlayPosition.fraction(-1f) == 0f);
        check(CompanionOverlayPosition.fraction(2f) == 1f);
    }
    @org.junit.Test public void snappedEdgeAndBottomPanelGeometry() { verifySnapAndPanel(); }
    private static void verifySnapAndPanel() {
        check(CompanionOverlayPosition.snapHorizontal(.2f) == 0f);
        check(CompanionOverlayPosition.snapHorizontal(.9f) == 1f);
        check(CompanionOverlayPosition.snapHorizontal(.5f) == 1f);
        check(CompanionOverlayPosition.snapHorizontal(Float.NaN) == 1f);
        float snapped = CompanionOverlayPosition.snapHorizontal(CompanionOverlayPosition.fractionAt(260, 480, 60, 8));
        check(CompanionOverlayPosition.atFraction(snapped, 480, 60, 8) == 412);
        check(CompanionOverlayPosition.atFraction(snapped, 900, 60, 8) == 832);
        check(CompanionOverlayPosition.panelWidth(480, 12, 760) == 456);
        check(CompanionOverlayPosition.panelWidth(960, 12, 760) == 760);
        check(CompanionOverlayPosition.panelWidth(15, 12, 760) == 0);
        check(CompanionOverlayPosition.panelHeight(880, 8, 660) == (int)(864*.72f));
        check(CompanionOverlayPosition.panelHeight(1600, 8, 660) == 660);
        check(CompanionOverlayPosition.panelHeight(8, 8, 660) == 0);
    }
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Companion overlay geometry");
    }
    public static void main(String[] args) {
        verify();
        verifySnapAndPanel();
        System.out.println("CompanionOverlayPositionTest: original checks and 12 snap/panel assertions passed");
    }
}

