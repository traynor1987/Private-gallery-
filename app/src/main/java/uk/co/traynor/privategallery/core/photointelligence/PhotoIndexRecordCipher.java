package uk.co.traynor.privategallery.core.photointelligence;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Inactive offline codec for a future encrypted incremental vault index.
 * No storage, key acquisition, scan scheduling, provider access or grant of
 * authority. Caller must obtain a distinct authenticated space key and check
 * live row/model/index identity before using or retaining any record.
 */
public final class PhotoIndexRecordCipher {
    private PhotoIndexRecordCipher() {}
    public enum Space { PRIMARY, HIDDEN }
    private static final int DIM = 512, NONCE = 12, TAG = 16;
    private static final int BODY = Double.BYTES + DIM * Float.BYTES;
    private static final int ENVELOPE = 1 + NONCE + BODY + TAG;
    private static final byte VERSION = 1;

    public record Binding(Space space, String itemId, String revision,
                          String semanticPin, String sensitivePin, String tokenizerPin,
                          long generation) {
        public Binding {
            Objects.requireNonNull(space);
            if (itemId == null || !itemId.matches("[A-Za-z0-9_-]{1,200}") ||
                revision == null || !revision.matches("[0-9a-f]{64}:[1-9][0-9]{0,7}") ||
                Long.parseLong(revision.substring(65)) > 16L * 1024 * 1024 ||
                !validPin(semanticPin) || !validPin(sensitivePin) || !validPin(tokenizerPin) ||
                generation <= 0)
                throw new IllegalArgumentException("Invalid index binding");
        }
        private static boolean validPin(String value) {
            return value != null && value.matches("[0-9a-f]{64}");
        }
        // Never persist this byte representation: the item ID is authenticated
        // additional data, not plaintext in the encrypted envelope.
        private byte[] aad() {
            String[] fields = {"NOVAOS107-VAULT-INDEX-V1", space.name(), itemId, revision,
                semanticPin, sensitivePin, tokenizerPin};
            int length = Long.BYTES;
            for (String field : fields) length += Integer.BYTES + field.length();
            ByteBuffer bytes = ByteBuffer.allocate(length);
            for (String field : fields) {
                bytes.putInt(field.length());
                // All input fields have already been restricted to ASCII.
                for (int i=0; i<field.length(); i++) bytes.put((byte) field.charAt(i));
            }
            return bytes.putLong(generation).array();
        }
        @Override public String toString() { return "Photo index binding (redacted)"; }
    }

    /** Keyed identity tag stays inside the authenticated encrypted catalogue.
     * A valid outer freshness witness can distinguish a superseded binding
     * from an unauthenticated inner entry without retaining raw metadata. */
    static byte[] bindingTag(Binding binding,byte[] key)throws GeneralSecurityException {
        if(key==null||key.length!=32)throw new GeneralSecurityException("Invalid index key");
        javax.crypto.Mac mac=javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(key,"HmacSHA256"));
        mac.update("NovaOS:F03:encrypted-binding-tag:v1".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        byte[] identity=binding.aad();
        try{return mac.doFinal(identity);}finally{Arrays.fill(identity,(byte)0);}
    }

    /** Caller owns returned arrays and must wipe copies after use. */
    public static final class Record implements AutoCloseable {
        private final Space owner;
        private final float[] image;
        private final BooleanSupplier authorized;
        private double sensitive;
        private boolean closed;
        private Record(Space owner,float[] image, double sensitive, BooleanSupplier authorized) {
            validate(image, sensitive);
            this.owner=Objects.requireNonNull(owner);
            this.image = image.clone();
            this.sensitive = sensitive;
            this.authorized = authorized;
        }
        private void requireCurrent() {
            if (closed) throw new IllegalStateException("Index record retired");
            try { current(authorized); }
            catch (RuntimeException e) { close(); throw e; }
        }
        synchronized boolean belongsTo(Space expected){requireCurrent();return owner==expected;}
        public synchronized float[] imageCopy() {
            requireCurrent();
            float[] copy = image.clone();
            try { requireCurrent(); return copy; }
            catch (RuntimeException e) { Arrays.fill(copy, 0f); throw e; }
        }
        public synchronized double sensitiveScore() {
            requireCurrent();
            double value = sensitive;
            requireCurrent();
            return value;
        }
        @Override public synchronized void close() {
            Arrays.fill(image, 0f); sensitive = 0; closed = true;
        }
    }

    private static void validate(float[] vector, double sensitive) {
        if (vector == null || vector.length != DIM || !Double.isFinite(sensitive) ||
            sensitive < 0 || sensitive > 1)
            throw new IllegalArgumentException("Invalid index record");
        double norm = 0;
        for (float v : vector) {
            if (!Float.isFinite(v) || Math.abs(v) > 1_000_000)
                throw new IllegalArgumentException("Invalid index vector");
            norm += (double) v * v;
        }
        if (norm == 0) throw new IllegalArgumentException("Invalid index vector");
    }

    private static void current(BooleanSupplier authorized) {
        if (authorized == null || !authorized.getAsBoolean())
            throw new SecurityException("Index authority ended");
    }
    private static Cipher cipher(int mode, SecretKey key, byte[] nonce, byte[] aad)
            throws GeneralSecurityException {
        if (key == null || !key.getAlgorithm().equalsIgnoreCase("AES"))
            throw new GeneralSecurityException("Wrong index key algorithm");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        if (mode == Cipher.ENCRYPT_MODE) {
            // Let the provider create a fresh IV; AndroidKeyStore's
            // randomized-encryption-required keys reject caller-set IVs.
            c.init(mode, key);
            if (c.getParameters() == null) throw new GeneralSecurityException("Missing generated GCM parameters");
            GCMParameterSpec generated = c.getParameters().getParameterSpec(GCMParameterSpec.class);
            if (generated.getTLen() != 128 || generated.getIV().length != NONCE)
                throw new GeneralSecurityException("Unsupported generated GCM parameters");
        } else {
            c.init(mode, key, new GCMParameterSpec(128, nonce));
        }
        c.updateAAD(aad);
        return c;
    }

    /** Encrypts only query-independent image embedding and sensitive score.
     * No query text, filename, thumbnail, pixels, text embedding or metadata
     * appear in the envelope. Any storage layer must be separately reviewed. */
    public static byte[] seal(Binding binding, SecretKey key, BooleanSupplier authorized,
                              float[] image, double sensitive) {
        current(authorized);
        Objects.requireNonNull(binding);
        if (image == null || image.length != DIM) throw new IllegalArgumentException("Invalid index record");
        float[] snapshot = image.clone();
        byte[] plain = new byte[BODY], aad = binding.aad(), nonce = null, enc = null;
        try {
            validate(snapshot, sensitive);
            ByteBuffer out = ByteBuffer.wrap(plain);
            out.putDouble(sensitive);
            for (float value : snapshot) out.putFloat(value);
            current(authorized);
            Cipher encrypt = cipher(Cipher.ENCRYPT_MODE, key, null, aad);
            nonce = encrypt.getIV();
            enc = encrypt.doFinal(plain);
            current(authorized);
            if (enc.length != BODY + TAG) throw new SecurityException("Invalid index envelope");
            return ByteBuffer.allocate(ENVELOPE).put(VERSION).put(nonce).put(enc).array();
        } catch (GeneralSecurityException e) {
            throw new SecurityException("Index record encryption failed");
        } finally {
            Arrays.fill(plain, (byte) 0); Arrays.fill(aad, (byte) 0);
            if (nonce != null) Arrays.fill(nonce, (byte) 0); if (enc != null) Arrays.fill(enc, (byte) 0);
            Arrays.fill(snapshot, 0f);
        }
    }

    public static Record open(Binding binding, SecretKey key, BooleanSupplier authorized,
                              byte[] envelope) {
        current(authorized);
        Objects.requireNonNull(binding);
        if (envelope == null || envelope.length != ENVELOPE || envelope[0] != VERSION)
            throw new SecurityException("Invalid index envelope");
        byte[] nonce = Arrays.copyOfRange(envelope, 1, 1 + NONCE);
        byte[] enc = Arrays.copyOfRange(envelope, 1 + NONCE, ENVELOPE);
        byte[] aad = binding.aad(), plain = null;
        float[] image = new float[DIM];
        Record result = null;
        try {
            current(authorized);
            plain = cipher(Cipher.DECRYPT_MODE, key, nonce, aad).doFinal(enc);
            current(authorized);
            if (plain.length != BODY) throw new SecurityException("Invalid index record");
            ByteBuffer in = ByteBuffer.wrap(plain);
            double score = in.getDouble();
            for (int i=0; i<DIM; i++) image[i] = in.getFloat();
            result = new Record(binding.space(),image, score, authorized);
            current(authorized);
            Record delivered = result; result = null;
            return delivered;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new SecurityException("Index record authentication failed");
        } finally {
            if (result != null) result.close();
            Arrays.fill(nonce, (byte) 0); Arrays.fill(enc, (byte) 0); Arrays.fill(aad, (byte) 0);
            if (plain != null) Arrays.fill(plain, (byte) 0);
            Arrays.fill(image, 0f);
        }
    }
}
