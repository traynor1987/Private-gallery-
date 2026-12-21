package uk.co.traynor.privategallery.novaos2;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Byte-for-byte comparison of two already authorized, size-bounded local documents. */
final class StorageByteCheck {
    private static final int CHUNK = 32 * 1024;
    private StorageByteCheck() {}

    private static void check(BooleanSupplier allowed) {
        if (!allowed.getAsBoolean()) throw new IllegalStateException("Review retired");
    }

    private static boolean fill(InputStream stream, byte[] bytes, int count,
                                BooleanSupplier allowed) throws IOException {
        int offset = 0;
        while (offset < count) {
            check(allowed);
            int read = stream.read(bytes, offset, count - offset);
            check(allowed);
            if (read <= 0 || read > count - offset) return false;
            offset += read;
        }
        return true;
    }

    static boolean equal(InputStream first, InputStream second, long expectedBytes,
                         BooleanSupplier allowed) throws IOException {
        if (expectedBytes <= 0) throw new IllegalArgumentException("Positive length required");
        byte[] left = new byte[CHUNK];
        byte[] right = new byte[CHUNK];
        try {
            long remaining = expectedBytes;
            while (remaining > 0) {
                int count = (int) Math.min(CHUNK, remaining);
                if (!fill(first, left, count, allowed) || !fill(second, right, count, allowed)) return false;
                check(allowed);
                if (!Arrays.equals(left, 0, count, right, 0, count)) return false;
                remaining -= count;
            }
            check(allowed);
            int endLeft = first.read();
            check(allowed);
            int endRight = second.read();
            check(allowed);
            return endLeft == -1 && endRight == -1;
        } finally {
            Arrays.fill(left, (byte) 0);
            Arrays.fill(right, (byte) 0);
        }
    }
}
