package uk.co.traynor.privategallery.core.companion;

public final class CompanionOverlayPositionTest {
    @org.junit.Test public void snapsInsideSafeBoundsAndRestoresAcrossResizing() { verify(); }

    private static void verify() {
        check(CompanionOverlayPosition.atFraction(0f, 480, 60, 8) == 8);
        check(CompanionOverlayPosition.atFraction(1f, 480, 60, 8) == 412);
        check(CompanionOverlayPosition.clamp(-500, 480, 60, 8) == 8);
        check(CompanionOverlayPosition.clamp(2000, 480, 60, 8) == 412);
        check(!CompanionOverlayPosition.nearerRight(190, 480, 60, 8));
        check(CompanionOverlayPosition.nearerRight(230, 480, 60, 8));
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
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Companion overlay geometry");
    }
    public static void main(String[] args) {
        verify();
        System.out.println("CompanionOverlayPositionTest: 15 assertions passed");
    }
}
