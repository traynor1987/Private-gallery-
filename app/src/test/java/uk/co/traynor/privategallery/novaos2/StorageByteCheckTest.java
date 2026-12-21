package uk.co.traynor.privategallery.novaos2;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;

public final class StorageByteCheckTest {
    private static void verify(boolean value) { if (!value) throw new AssertionError(); }
    private static InputStream input(byte[] data) { return new ByteArrayInputStream(data); }
    private static boolean eq(byte[] a, byte[] b, long n) throws IOException {
        return StorageByteCheck.equal(input(a), input(b), n, () -> true);
    }

    @Test public void exactBytesAndLengthOnly() throws IOException {
        byte[] a = new byte[65_543];
        for (int index = 0; index < a.length; index++) a[index] = (byte) (index * 17);
        verify(eq(a, a.clone(), a.length));
        for (int index : new int[] {0, 32767, 32768, a.length - 1}) {
            byte[] different = a.clone();
            different[index] ^= 1;
            verify(!eq(a, different, a.length));
        }
        verify(!eq(a, Arrays.copyOf(a, a.length - 1), a.length));
        verify(!eq(a, Arrays.copyOf(a, a.length + 1), a.length));
        verify(!eq(a, a, a.length - 1));
        verify(!eq(a, a, a.length + 1));
        try { eq(a, a, 0); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}
    }

    @Test public void fragmentedReadsAndNoProgress() throws IOException {
        byte[] a = new byte[65_543];
        Arrays.fill(a, (byte) 45);
        InputStream fragmented = new ByteArrayInputStream(a) {
            @Override public synchronized int read(byte[] b, int off, int len) {
                return super.read(b, off, Math.min(3, len));
            }
        };
        verify(StorageByteCheck.equal(input(a), fragmented, a.length, () -> true));
        InputStream stalled = new ByteArrayInputStream(a) {
            @Override public synchronized int read(byte[] b, int off, int len) { return 0; }
        };
        verify(!StorageByteCheck.equal(stalled, input(a), a.length, () -> true));
    }

    @Test public void revocationDuringReadOrEndNeverCertifies() throws IOException {
        AtomicBoolean allowed = new AtomicBoolean(true);
        byte[] a = {1, 2, 3};
        InputStream revoked = new ByteArrayInputStream(a) {
            @Override public synchronized int read(byte[] b, int off, int len) {
                int read = super.read(b, off, len);
                allowed.set(false);
                return read;
            }
        };
        try {
            StorageByteCheck.equal(input(a), revoked, a.length, allowed::get);
            throw new AssertionError();
        } catch (IllegalStateException expected) {}
        allowed.set(true);
        InputStream revokedAtEnd = new ByteArrayInputStream(a) {
            @Override public synchronized int read() {
                allowed.set(false);
                return super.read();
            }
        };
        try {
            StorageByteCheck.equal(input(a), revokedAtEnd, a.length, allowed::get);
            throw new AssertionError();
        } catch (IllegalStateException expected) {}
    }
    public static void main(String[] ignored) throws IOException {
        StorageByteCheckTest t = new StorageByteCheckTest();
        t.exactBytesAndLengthOnly();
        t.fragmentedReadsAndNoProgress();
        t.revocationDuringReadOrEndNeverCertifies();
        System.out.println("PASS 3 StorageByteCheck fixtures");
    }
}
