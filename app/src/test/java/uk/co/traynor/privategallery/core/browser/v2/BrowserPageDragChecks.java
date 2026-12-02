package uk.co.traynor.privategallery.core.browser.v2;

public final class BrowserPageDragChecks {
    public static void main(String[] args) {
        verify();
    }

    public static void verify() {
        delayedOffsetsConsumeFingerTravelOnce();
        reversalDiscardsUnmatchedOutgoingTravel();
        tapsHorizontalDragsAndStationaryDocumentsSupplyNoScroll();
        stalledRendererCannotAttributeLaterScroll();
    }

    private static void delayedOffsetsConsumeFingerTravelOnce() {
        BrowserPageDrag drag = new BrowserPageDrag(20, 250, 8);
        expect(0, drag.consumeScroll(300, 0));
        drag.move(20, 210);
        drag.move(20, 150);
        // Chromium may first report the page position after the final touch sample.
        drag.release(110);
        expect(0, drag.consumeScroll(0, 115));
        expect(42, drag.consumeScroll(42, 130));
        expect(58, drag.consumeScroll(140, 145));
        expect(0, drag.consumeScroll(1000, 160));
        if (drag.hasPendingTravel()) throw new AssertionError("Fling exceeded finger travel");
    }

    private static void reversalDiscardsUnmatchedOutgoingTravel() {
        BrowserPageDrag drag = new BrowserPageDrag(20, 100, 8);
        drag.move(20, 30);
        expect(40, drag.consumeScroll(40, 5));
        drag.move(20, 95);
        expect(0, drag.consumeScroll(29, 15));
        expect(-24, drag.consumeScroll(-24, 20));
        expect(-41, drag.consumeScroll(-200, 25));
        expect(0, drag.consumeScroll(-1, 30));
    }

    private static void tapsHorizontalDragsAndStationaryDocumentsSupplyNoScroll() {
        BrowserPageDrag drag = new BrowserPageDrag(0, 100, 8);
        if (drag.move(0, 94)) throw new AssertionError("Tap jitter became a drag");
        if (drag.move(80, 70)) throw new AssertionError("Horizontal swipe became a vertical drag");
        expect(0, drag.consumeScroll(400, 15));

        BrowserPageDrag nested = new BrowserPageDrag(0, 300, 8);
        if (!nested.move(0, 160)) throw new AssertionError("Vertical swipe was missed");
        expect(0, nested.consumeScroll(0, 20));
        expect(0, nested.consumeScroll(-300, 30));
    }

    private static void stalledRendererCannotAttributeLaterScroll() {
        BrowserPageDrag drag = new BrowserPageDrag(0, 300, 8);
        drag.move(0, 180);
        long expiresAt = drag.release(100);
        if (drag.move(0, 100)) throw new AssertionError("Released gesture accepted more finger travel");
        expect(15, drag.consumeScroll(15, expiresAt - 1));
        expect(0, drag.consumeScroll(75, expiresAt));
        expect(0, drag.consumeScroll(75, expiresAt + 5000));

        BrowserPageDrag next = new BrowserPageDrag(0, 300, 8);
        next.move(0, 360);
        expect(-60, next.consumeScroll(-200, expiresAt + 5000));
    }

    private static void expect(int expected, int actual) {
        if (expected != actual) throw new AssertionError("Expected " + expected + "px, got " + actual + "px");
    }
}
