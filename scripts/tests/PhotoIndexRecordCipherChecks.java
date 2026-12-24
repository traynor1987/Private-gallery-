import uk.co.traynor.privategallery.core.photointelligence.PhotoIndexRecordCipher;
import uk.co.traynor.privategallery.core.photointelligence.PhotoIndexRecordCipher.Binding;
import uk.co.traynor.privategallery.core.photointelligence.PhotoIndexRecordCipher.Space;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.spec.SecretKeySpec;

public final class PhotoIndexRecordCipherChecks {
    static int checks;
    static void check(boolean ok) { if (!ok) throw new AssertionError("check " + checks); checks++; }
    static void refused(Runnable action) {
        try { action.run(); throw new AssertionError("Unexpected success"); }
        catch (SecurityException | IllegalArgumentException | IllegalStateException expected) { checks++; }
    }
    static Binding binding(Space space, String id, String rev, String model, long generation) {
        return new Binding(space, id, rev, model, "b".repeat(64), "c".repeat(64), generation);
    }
    public static void main(String[] args) {
        var primaryKey = new SecretKeySpec(new byte[32], "AES");
        byte[] other = new byte[32]; Arrays.fill(other, (byte) 6);
        var hiddenKey = new SecretKeySpec(other, "AES");
        String rev = "d".repeat(64)+":100", model = "a".repeat(64);
        var b = binding(Space.PRIMARY, "photo-test-1", rev, model, 1);
        float[] v = new float[512]; v[0] = 1; v[25] = .5f;
        byte[] a = PhotoIndexRecordCipher.seal(b, primaryKey, () -> true, v, .25);
        byte[] repeat = PhotoIndexRecordCipher.seal(b, primaryKey, () -> true, v, .25);
        check(!Arrays.equals(a, repeat));
        check(!new String(a, java.nio.charset.StandardCharsets.ISO_8859_1).contains("photo-test-1"));
        try (var r = PhotoIndexRecordCipher.open(b, primaryKey, () -> true, a)) {
            check(Arrays.equals(v, r.imageCopy())); check(r.sensitiveScore() == .25);
            float[] copy = r.imageCopy(); copy[0] = 13; check(r.imageCopy()[0] == 1); Arrays.fill(copy, 0);
        }
        var r = PhotoIndexRecordCipher.open(b, primaryKey, () -> true, a); r.close();
        refused(r::imageCopy); refused(r::sensitiveScore);
        refused(() -> PhotoIndexRecordCipher.open(b, hiddenKey, () -> true, a));
        refused(() -> PhotoIndexRecordCipher.open(binding(Space.HIDDEN, "photo-test-1", rev, model, 1), primaryKey, () -> true, a));
        refused(() -> PhotoIndexRecordCipher.open(binding(Space.PRIMARY, "photo-test-2", rev, model, 1), primaryKey, () -> true, a));
        refused(() -> PhotoIndexRecordCipher.open(binding(Space.PRIMARY, "photo-test-1", rev.replace(":100", ":101"), model, 1), primaryKey, () -> true, a));
        refused(() -> PhotoIndexRecordCipher.open(binding(Space.PRIMARY, "photo-test-1", rev, "e".repeat(64), 1), primaryKey, () -> true, a));
        refused(() -> PhotoIndexRecordCipher.open(new Binding(Space.PRIMARY, "photo-test-1", rev, model, "e".repeat(64), "c".repeat(64), 1), primaryKey, () -> true, a));
        refused(() -> PhotoIndexRecordCipher.open(new Binding(Space.PRIMARY, "photo-test-1", rev, model, "b".repeat(64), "e".repeat(64), 1), primaryKey, () -> true, a));
        refused(() -> PhotoIndexRecordCipher.open(binding(Space.PRIMARY, "photo-test-1", rev, model, 2), primaryKey, () -> true, a));
        refused(() -> PhotoIndexRecordCipher.open(b, primaryKey, () -> false, a));
        refused(() -> PhotoIndexRecordCipher.seal(b, primaryKey, () -> false, v, .25));
        AtomicInteger gate = new AtomicInteger();
        refused(() -> PhotoIndexRecordCipher.open(b, primaryKey, () -> gate.incrementAndGet() < 3, a));
        gate.set(0);
        refused(() -> PhotoIndexRecordCipher.open(b, primaryKey, () -> gate.incrementAndGet() < 4, a));
        gate.set(0);
        refused(() -> PhotoIndexRecordCipher.seal(b, primaryKey, () -> gate.incrementAndGet() < 3, v, .25));
        byte[] tampered = a.clone(); tampered[tampered.length-1] ^= 1;
        refused(() -> PhotoIndexRecordCipher.open(b, primaryKey, () -> true, tampered));
        byte[] nonceTamper = a.clone(); nonceTamper[2] ^= 1;
        refused(() -> PhotoIndexRecordCipher.open(b, primaryKey, () -> true, nonceTamper));
        refused(() -> PhotoIndexRecordCipher.open(b, primaryKey, () -> true, Arrays.copyOf(a, a.length - 1)));
        byte[] version = a.clone(); version[0] = 2;
        refused(() -> PhotoIndexRecordCipher.open(b, primaryKey, () -> true, version));
        refused(() -> PhotoIndexRecordCipher.seal(b, primaryKey, () -> true, new float[511], .25));
        refused(() -> PhotoIndexRecordCipher.seal(b, primaryKey, () -> true, new float[512], .25));
        refused(() -> PhotoIndexRecordCipher.seal(b, primaryKey, () -> true, v, 1.1));
        refused(() -> PhotoIndexRecordCipher.seal(b, primaryKey, () -> true, v, Double.NaN));
        float[] nonfinite = v.clone(); nonfinite[1] = Float.NaN;
        refused(() -> PhotoIndexRecordCipher.seal(b, primaryKey, () -> true, nonfinite, .25));
        refused(() -> binding(Space.PRIMARY, "photo\n1", rev, model, 1));
        refused(() -> binding(Space.PRIMARY, "photo-test-1", rev, model, 0));
        refused(() -> binding(Space.PRIMARY, "photo-test-1", rev.replace(":100", ":99999999"), model, 1));
        check(!b.toString().contains("photo-test-1"));
        var live = new java.util.concurrent.atomic.AtomicBoolean(true);
        var retired = PhotoIndexRecordCipher.open(b, primaryKey, live::get, a);
        live.set(false); refused(retired::imageCopy);
        live.set(true); refused(retired::sensitiveScore);
        float[] changing = v.clone();
        AtomicInteger calls = new AtomicInteger();
        byte[] snap = PhotoIndexRecordCipher.seal(b, primaryKey, () -> {
            if (calls.incrementAndGet() == 2) changing[0] = Float.NaN;
            return true;
        }, changing, .25);
        try (var opened = PhotoIndexRecordCipher.open(b, primaryKey, () -> true, snap)) {
            check(Arrays.equals(v, opened.imageCopy()));
        }
        System.out.println("PASS " + checks + " encrypted index foundation assertions");
    }
}
