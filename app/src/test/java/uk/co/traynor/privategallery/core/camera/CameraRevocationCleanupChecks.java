package uk.co.traynor.privategallery.core.camera;

public final class CameraRevocationCleanupChecks {
    private static int checks;
    private static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("revocation cleanup check " + checks);
    }

    public static void main(String[] args) {
        CaptureInputGate gate = new CaptureInputGate();
        check(gate.begin(1000));
        gate.revoke();
        StringBuilder attempts = new StringBuilder();
        int failures = CameraRevocationCleanup.attemptAll(
            () -> { attempts.append("S"); check(!gate.begin(5000)); throw new IllegalStateException("synthetic stop failure"); },
            () -> { attempts.append("T"); throw new SecurityException("synthetic torch failure"); },
            () -> attempts.append("U")
        );
        check(failures == 2);
        check("STU".contentEquals(attempts));
        gate.finished(6000);
        check(!gate.begin(7000));

        StringBuilder failedUnbind = new StringBuilder();
        check(CameraRevocationCleanup.attemptAll(
            () -> failedUnbind.append("S"),
            () -> failedUnbind.append("T"),
            () -> { failedUnbind.append("U"); throw new IllegalStateException("synthetic unbind failure"); }
        ) == 1);
        check("STU".contentEquals(failedUnbind));

        StringBuilder observer = new StringBuilder();
        check(CameraRevocationCleanup.attemptAll(
            () -> { observer.append("E"); throw new IllegalStateException("synthetic observer failure"); },
            () -> observer.append("Z"),
            () -> observer.append("F")
        ) == 1);
        check("EZF".contentEquals(observer));
        check(CameraRevocationCleanup.attemptAll(() -> {}, () -> {}, () -> {}) == 0);
        System.out.println(checks + " camera revocation cleanup checks passed");
    }
}
