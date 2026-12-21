package uk.co.traynor.privategallery.novaos2;

import static uk.co.traynor.privategallery.novaos2.NovaPrivacyMedia.*;

public final class NovaPrivacyMediaTest {
    private static void check(NovaPrivacyMedia expected, NovaPrivacyMedia actual) {
        if (actual != expected) throw new AssertionError(expected + " != " + actual);
    }
    @org.junit.Test public void legacyAndApi33NeverReportSelectedMedia() {
        check(LEGACY, from(32, null, null, null, true));
        check(OFF, from(32, null, null, null, false));
        check(UNAVAILABLE, from(32, null, null, null, null));
        check(IMAGES, from(33, true, false, true, null));
        check(OFF, from(33, false, false, true, null));
        check(VIDEOS, from(33, false, true, null, null));
    }
    @org.junit.Test public void api34AndLaterKeepPartialDistinctFromFull() {
        check(SELECTED, from(34, false, false, true, null));
        check(IMAGES_SELECTED, from(34, true, false, true, null));
        check(VIDEOS_SELECTED, from(34, false, true, true, null));
        check(FULL, from(37, true, true, false, null));
        check(FULL, from(37, true, true, true, null));
        check(OFF, from(37, false, false, false, null));
    }
    @org.junit.Test public void unknownGrantCannotClaimFullOrDenied() {
        check(UNAVAILABLE, from(37, true, false, null, null));
        check(UNAVAILABLE, from(37, null, true, true, null));
        check(UNAVAILABLE, from(33, true, null, null, null));
    }
    public static void main(String[] args) {
        NovaPrivacyMediaTest t = new NovaPrivacyMediaTest();
        t.legacyAndApi33NeverReportSelectedMedia();
        t.api34AndLaterKeepPartialDistinctFromFull();
        t.unknownGrantCannotClaimFullOrDenied();
        System.out.println("3 NovaPrivacyMedia host tests passed (15 cases)");
    }
}
