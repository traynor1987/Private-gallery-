package uk.co.traynor.privategallery.core.permissions;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Unwired C03 persistent restriction envelope. Only Ask and Deny are representable;
 * it cannot encode an allowance or produce an operation ticket. Caller must supply
 * a distinct authenticated space key, current profile/scope, and trusted durable
 * expected generation/revision. Does not create files or read keys/preferences.
 */
public final class CapabilityRestrictionEnvelope {
    private static final byte VERSION = 1;
    private static final int IV_BYTES = 12, TAG_BYTES = 16, SIZE = 1 + IV_BYTES + 1 + TAG_BYTES;
    private static final byte ASK = 1, DENY = 2;
    public enum Restriction { ASK, DENY, UNAVAILABLE_DENY }
    public record Binding(LocalCapabilityPolicy.Space space, String profileId,
                          LocalCapabilityPolicy.Scope scope, long generation, long revision) {
        public Binding {
            Objects.requireNonNull(space);
            Objects.requireNonNull(scope);
            if (profileId == null || !profileId.matches("[A-Za-z0-9_-]{1,128}") ||
                    generation <= 0 || revision <= 0)
                throw new IllegalArgumentException("Invalid restriction binding");
            switch (scope.capability()) {
                case LOCAL_TASK_READ, LOCAL_CONTACT_READ, LOCAL_CALENDAR_READ: break;
                default: throw new IllegalArgumentException("Ineligible capability");
            }
        }
        @Override public String toString() { return "CapabilityRestrictionBinding(redacted)"; }
    }
    private CapabilityRestrictionEnvelope() {}

    private static boolean live(BooleanSupplier authority) {
        try { return authority != null && authority.getAsBoolean(); }
        catch (RuntimeException failure) { return false; }
    }
    private static byte[] aad(Binding b) {
        // Unambiguous fixed schema; all strings validated as bounded opaque identifiers.
        try {
            var bytes = new ByteArrayOutputStream();
            var out = new DataOutputStream(bytes);
            field(out, "novaos107-capability-restriction");
            out.writeByte(VERSION);
            field(out, b.space().name());
            field(out, b.profileId());
            field(out, b.scope().applicationId());
            field(out, b.scope().accountId());
            field(out, b.scope().providerId());
            field(out, b.scope().capability().name());
            out.writeLong(b.generation());
            out.writeLong(b.revision());
            out.flush();
            return bytes.toByteArray();
        } catch (IOException impossible) { throw new IllegalStateException("Cannot encode restriction binding", impossible); }
    }
    private static void field(DataOutputStream out, String value) throws IOException {
        byte[] data = value.getBytes(StandardCharsets.US_ASCII);
        out.writeShort(data.length);
        out.write(data);
    }
    /** Owner review and live protection remain required at the real commit boundary.
     * Explicit false, stale/invalid authority, null binding/key and unsupported state refuse. */
    public static byte[] seal(Binding binding, SecretKey key, Restriction restriction,
                              boolean explicitReview, BooleanSupplier authority) {
        if (binding == null || key == null || !explicitReview || !live(authority) ||
                (restriction != Restriction.ASK && restriction != Restriction.DENY))
            throw new SecurityException("Restriction review or authority unavailable");
        byte[] payload = { restriction == Restriction.ASK ? ASK : DENY };
        byte[] ciphertext = null;
        byte[] result = null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            // Provider generates the IV; AndroidKeyStore can enforce randomized encryption.
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = cipher.getIV();
            if (iv == null || iv.length != IV_BYTES) throw new GeneralSecurityException("Invalid IV");
            cipher.updateAAD(aad(binding));
            ciphertext = cipher.doFinal(payload);
            if (ciphertext.length != 1 + TAG_BYTES) throw new GeneralSecurityException("Invalid envelope");
            result = new byte[SIZE];
            result[0] = VERSION;
            System.arraycopy(iv, 0, result, 1, IV_BYTES);
            System.arraycopy(ciphertext, 0, result, 1 + IV_BYTES, ciphertext.length);
            if (!live(authority)) throw new SecurityException("Restriction authority retired");
            return result;
        } catch (GeneralSecurityException | RuntimeException failure) {
            if (result != null) Arrays.fill(result, (byte) 0);
            throw new SecurityException("Restriction encryption refused");
        } finally {
            Arrays.fill(payload, (byte) 0);
            if (ciphertext != null) Arrays.fill(ciphertext, (byte) 0);
        }
    }

    /** Missing, unknown or unauthenticated records are restrictive; never infer Ask.
     * Caller owns expected binding from an authenticated rollback-protected catalogue.
     * No actual storage/authority transaction is implemented by this codec. */
    public static Restriction open(Binding expected, SecretKey key, byte[] envelope, BooleanSupplier authority) {
        if (expected == null || key == null || envelope == null || envelope.length != SIZE ||
                !live(authority)) return Restriction.UNAVAILABLE_DENY;
        byte[] snapshot = envelope.clone();
        byte[] clear = null;
        try {
            if (snapshot[0] != VERSION) return Restriction.UNAVAILABLE_DENY;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BYTES * 8, snapshot, 1, IV_BYTES));
            cipher.updateAAD(aad(expected));
            clear = cipher.doFinal(snapshot, 1 + IV_BYTES, SIZE - 1 - IV_BYTES);
            if (clear.length != 1 || !live(authority)) return Restriction.UNAVAILABLE_DENY;
            return switch (clear[0]) {
                case ASK -> Restriction.ASK;
                case DENY -> Restriction.DENY;
                default -> Restriction.UNAVAILABLE_DENY;
            };
        } catch (GeneralSecurityException | RuntimeException failure) {
            return Restriction.UNAVAILABLE_DENY;
        } finally {
            if (clear != null) Arrays.fill(clear, (byte) 0);
            Arrays.fill(snapshot, (byte) 0);
        }
    }
}
