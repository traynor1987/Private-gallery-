package uk.co.traynor.privategallery.core.companion;

import org.junit.Test;

public final class CompanionDockPolicyTest {
    @Test public void swapsOnlyWithDeliberateInwardMotion() {
        for (boolean start : new boolean[]{false, true}) {
            for (boolean rtl : new boolean[]{false, true}) {
                float inward = start != rtl ? 1f : -1f;
                check(CompanionDockPolicy.shouldSwap(start, rtl, inward * 24f));
                check(CompanionDockPolicy.shouldSwap(start, rtl, inward * 50f));
                check(!CompanionDockPolicy.shouldSwap(start, rtl, inward * 23.9f));
                check(!CompanionDockPolicy.shouldSwap(start, rtl, -inward * 50f));
                check(!CompanionDockPolicy.shouldSwap(start, rtl, 0f));
                check(!CompanionDockPolicy.shouldSwap(start, rtl, Float.NaN));
                check(!CompanionDockPolicy.shouldSwap(start, rtl, Float.NEGATIVE_INFINITY));
                check(!CompanionDockPolicy.shouldSwap(start, rtl, Float.POSITIVE_INFINITY));
            }
        }
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("Dock policy expectation failed");
    }

    public static void main(String[] args) {
        new CompanionDockPolicyTest().swapsOnlyWithDeliberateInwardMotion();
        System.out.println("CompanionDockPolicyTest: 32 assertions passed");
    }
}
