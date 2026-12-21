package uk.co.traynor.privategallery.core.brain;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Isolated C02 synthetic sync protocol. No app activation, server requests,
 * production key custody, authority minting or durable anti-rollback claims.
 */
final class PrimaryMemorySyncPolicy {
    private PrimaryMemorySyncPolicy() {}
    static final int MAX_ENVELOPE = PrimaryMemoryPolicy.MAX_SNAPSHOT_BYTES + 28;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int FORMAT = 1;

    record Cursor(UUID stream, long generation, long revision) {}
    record Review(PrimaryMemoryPolicy.Authority exactAuthority,
                  PrimaryMemoryPolicy.State exactSnapshot, long exactLocalRevision,
                  Cursor exactCursor, boolean confirmed) {
        @Override public String toString() { return "MemorySyncReview[redacted]"; }
    }
    record Sealed(Cursor cursor, String envelope, String digest) {
        @Override public String toString() { return "MemorySyncSealed[redacted]"; }
    }
    record Receipt(Cursor cursor, String digest, String state) {
        @Override public String toString() { return "MemorySyncReceipt[redacted]"; }
    }

    private static boolean validId(UUID id) {
        return id != null && (id.getMostSignificantBits() != 0 || id.getLeastSignificantBits() != 0);
    }
    private static boolean validCursor(Cursor c, boolean acknowledged) {
        return c != null && validId(c.stream()) && c.generation() >= 1
            && c.generation() <= PrimaryMemoryPolicy.MAX_REVISION
            && c.revision() >= (acknowledged ? 0 : 1)
            && c.revision() <= PrimaryMemoryPolicy.MAX_REVISION;
    }
    private static byte[] aad(Cursor cursor) {
        UUID id = cursor.stream();
        return ByteBuffer.allocate(36).putInt(FORMAT)
            .putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits())
            .putLong(cursor.generation()).putLong(cursor.revision()).array();
    }
    private static String digest(byte[] envelope) throws GeneralSecurityException {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(envelope);
        try {
            char[] hex = "0123456789abcdef".toCharArray();
            char[] output = new char[bytes.length * 2];
            for (int i = 0; i < bytes.length; i++) {
                int b = Byte.toUnsignedInt(bytes[i]);
                output[2 * i] = hex[b >>> 4]; output[2 * i + 1] = hex[b & 15];
            }
            return new String(output);
        } finally { Arrays.fill(bytes, (byte) 0); }
    }
    private static Sealed seal(Cursor cursor, PrimaryMemoryPolicy.State state, SecretKey key)
            throws GeneralSecurityException {
        if (!validCursor(cursor, false) || key == null) throw new IllegalArgumentException();
        byte[] plain = PrimaryMemoryPolicy.encodeStorage(state);
        byte[] encrypted = null, envelope = null, nonce = null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            nonce = cipher.getIV();
            if (nonce.length != NONCE_BYTES) throw new GeneralSecurityException("Nonce format");
            cipher.updateAAD(aad(cursor));
            encrypted = cipher.doFinal(plain);
            envelope = ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
            if (envelope.length > MAX_ENVELOPE) throw new GeneralSecurityException("Envelope limit");
            return new Sealed(cursor, Base64.getEncoder().encodeToString(envelope), digest(envelope));
        } finally {
            Arrays.fill(plain, (byte) 0);
            if (nonce != null) Arrays.fill(nonce, (byte) 0);
            if (encrypted != null) Arrays.fill(encrypted, (byte) 0);
            if (envelope != null) Arrays.fill(envelope, (byte) 0);
        }
    }

    /**
     * Only a separately reviewed exact remote envelope may be decoded; never
     * commits it or creates new consent. The caller must still prove durable
     * local generation/receipt authority before applying a recovered snapshot.
     */
    static PrimaryMemoryPolicy.State decodeSynthetic(Sealed expected, Receipt receipt,
            PrimaryMemoryPolicy.Authority current, boolean explicitReview, SecretKey key) {
        if (!explicitReview || expected == null || receipt == null || current == null
            || !current.optedIn() || current.space() != PrimaryMemoryPolicy.Space.PRIMARY
            || !validCursor(expected.cursor(), false)
            || current.generation() != expected.cursor().generation()
            || !"active".equals(receipt.state()) || !expected.cursor().equals(receipt.cursor()) || expected.digest() == null
            || !expected.digest().equals(receipt.digest()) || expected.envelope() == null
            || expected.envelope().length() > 4 * ((MAX_ENVELOPE + 2) / 3) || key == null) return null;
        byte[] bytes = null, plain = null;
        try {
            bytes = Base64.getDecoder().decode(expected.envelope());
            if (bytes.length < NONCE_BYTES + TAG_BITS / 8 + 32 || bytes.length > MAX_ENVELOPE
                || !Base64.getEncoder().encodeToString(bytes).equals(expected.envelope())
                || !digest(bytes).equals(expected.digest())) return null;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, bytes, 0, NONCE_BYTES));
            cipher.updateAAD(aad(expected.cursor()));
            plain = cipher.doFinal(bytes, NONCE_BYTES, bytes.length - NONCE_BYTES);
            PrimaryMemoryPolicy.State result = PrimaryMemoryPolicy.decodeStorage(plain);
            return PrimaryMemoryPolicy.retainedCount(result, current) >= 0 ? result : null;
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            return null;
        } finally {
            if (bytes != null) Arrays.fill(bytes, (byte) 0);
            if (plain != null) Arrays.fill(plain, (byte) 0);
        }
    }

    /** One exact reviewed pending snapshot, immutable retry envelope and terminal local retire. */
    static final class Session {
        private final PrimaryMemoryPolicy.Authority authority;
        private Cursor cursor;
        private Sealed pending;
        private long localRevision;
        private boolean retired;

        Session(PrimaryMemoryPolicy.Authority authority, Cursor cursor) {
            if (authority == null || !authority.optedIn() || authority.space() != PrimaryMemoryPolicy.Space.PRIMARY
                || !validId(authority.owner()) || !validId(authority.sessionRevision())
                || !validId(authority.consentRevision()) || !validCursor(cursor, true)
                || authority.generation() != cursor.generation()) throw new IllegalArgumentException();
            this.authority = authority;
            this.cursor = cursor;
        }
        private boolean live(PrimaryMemoryPolicy.Authority current) {
            return !retired && authority.equals(current);
        }
        synchronized boolean stage(PrimaryMemoryPolicy.Authority current, PrimaryMemoryPolicy.State snapshot,
                                   long revision, Review review, SecretKey key) {
            if (!live(current) || pending != null || revision < 1 || review == null || !review.confirmed()
                || !authority.equals(review.exactAuthority()) || snapshot != review.exactSnapshot()
                || revision != review.exactLocalRevision() || !cursor.equals(review.exactCursor())
                || PrimaryMemoryPolicy.retainedCount(snapshot, current) < 0
                || cursor.revision() >= PrimaryMemoryPolicy.MAX_REVISION) return false;
            try {
                pending = seal(new Cursor(cursor.stream(), cursor.generation(), cursor.revision() + 1), snapshot, key);
                localRevision = revision;
                return true;
            } catch (GeneralSecurityException | IllegalArgumentException ex) {
                return false;
            }
        }
        synchronized Sealed retry(PrimaryMemoryPolicy.Authority current, long expectedLocalRevision) {
            return live(current) && localRevision == expectedLocalRevision ? pending : null;
        }
        synchronized boolean acknowledge(PrimaryMemoryPolicy.Authority current, long expectedLocalRevision, Receipt receipt) {
            if (!live(current) || pending == null || localRevision != expectedLocalRevision || receipt == null
                || !"active".equals(receipt.state()) || !pending.cursor().equals(receipt.cursor()) || !pending.digest().equals(receipt.digest())) return false;
            cursor = pending.cursor();
            pending = null;
            localRevision = 0;
            return true;
        }
        synchronized Cursor cursor(PrimaryMemoryPolicy.Authority current) { return live(current) ? cursor : null; }
        synchronized void retire() { retired = true; pending = null; localRevision = 0; }
    }
}
