package uk.co.traynor.privategallery.launcher;

import org.junit.Test;

public final class ChristmasSnowPolicyTest {
    private static int checks;
    private static void verify(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    @Test public void snowfallOptInIndependentOfPalette() {
        for (int mask = 0; mask < 8; mask++) {
            boolean palette = (mask & 1) != 0, optIn = (mask & 2) != 0, selected = (mask & 4) != 0;
            verify(ChristmasSnowPolicy.snowSelected(palette, optIn, selected) == (selected && (palette || optIn)),
                "exact palette, opt-in and level case " + mask);
        }
        verify(!ChristmasSnowPolicy.snowSelected(false, false, true), "legacy inactive selected level stays off");
    }

    @Test public void allLifecyclePowerAndMotionInputsAreRequired() {
        for (int mask = 0; mask < 256; mask++) {
            boolean[] flags = new boolean[8];
            for (int i = 0; i < 8; i++) flags[i] = (mask & (1 << i)) != 0;
            boolean allowed = ChristmasSnowPolicy.animate(flags[0], flags[1], flags[2], flags[3],
                flags[4], flags[5], flags[6], flags[7]);
            verify(allowed == (mask == 223), "admission combination " + mask);
        }
        verify(ChristmasSnowPolicy.FRAME_DELAY_MS >= 40, "bounded update interval");
    }

    @Test public void boundedMonotonicPhaseDoesNotCatchUpAfterPause() {
        int phase = ChristmasSnowPolicy.PHASE_MS;
        verify(ChristmasSnowPolicy.advance(-1, 5) == 0, "invalid negative phase");
        verify(ChristmasSnowPolicy.advance(phase, 5) == 0, "invalid overflow phase");
        verify(ChristmasSnowPolicy.advance(5, -1) == 5, "clock rollback");
        verify(ChristmasSnowPolicy.advance(5, 0) == 5, "same frame");
        verify(ChristmasSnowPolicy.advance(5, 40) == 45, "ordinary frame");
        verify(ChristmasSnowPolicy.advance(5, Long.MAX_VALUE) == 105, "bounded gap");
        verify(ChristmasSnowPolicy.advance(phase - 10, 40) == 30, "periodic wrap");
        int current = 0;
        for (int i = 0; i < 3000; i++) {
            current = ChristmasSnowPolicy.advance(current, 40);
            verify(current >= 0 && current < phase, "finite cyclic phase");
        }
        verify(current == 0, "whole period");
    }

    public static void main(String[] args) {
        ChristmasSnowPolicyTest tests = new ChristmasSnowPolicyTest();
        tests.snowfallOptInIndependentOfPalette();
        tests.allLifecyclePowerAndMotionInputsAreRequired();
        tests.boundedMonotonicPhaseDoesNotCatchUpAfterPause();
        System.out.println("Christmas snowfall policy: " + checks + " assertions passed (3 test methods)");
    }
}
