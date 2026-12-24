package uk.co.traynor.privategallery.core.brain;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.UUID;

/** Exact configured VPS origin and bearer commitment; stored only inside the encrypted,
 * independently witnessed outbox. Never send this fingerprint or persist plaintext credentials.
 * Credential changes require the original reviewed configuration before any remote operation.
 */
final class PrimaryMemoryRouteBinding {
    private PrimaryMemoryRouteBinding() {}
    static String digest(UUID stream, String origin, String bearer) {
        if (stream == null || origin == null || origin.isEmpty() || bearer == null || bearer.isEmpty()) return null;
        byte[] endpoint = origin.getBytes(StandardCharsets.UTF_8);
        byte[] token = bearer.getBytes(StandardCharsets.UTF_8);
        byte[] fingerprint = null;
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            hash.update("nova-c02-reviewed-route-v1".getBytes(StandardCharsets.US_ASCII));
            hash.update(ByteBuffer.allocate(16).putLong(stream.getMostSignificantBits()).putLong(stream.getLeastSignificantBits()).array());
            hash.update(ByteBuffer.allocate(4).putInt(endpoint.length).array()); hash.update(endpoint);
            hash.update(ByteBuffer.allocate(4).putInt(token.length).array()); hash.update(token);
            fingerprint = hash.digest();
            StringBuilder hex = new StringBuilder(64);
            for (byte b : fingerprint) hex.append("0123456789abcdef".charAt((b & 255) >>> 4)).append("0123456789abcdef".charAt(b & 15));
            return hex.toString();
        } catch (Exception failure) { return null; }
        finally {
            Arrays.fill(endpoint, (byte) 0); Arrays.fill(token, (byte) 0);
            if (fingerprint != null) Arrays.fill(fingerprint, (byte) 0);
        }
    }
    static boolean matches(UUID stream, String origin, String bearer, String reviewed) {
        if (reviewed == null || !reviewed.matches("[0-9a-f]{64}")) return false;
        String current = digest(stream, origin, bearer);
        return current != null && MessageDigest.isEqual(current.getBytes(StandardCharsets.US_ASCII),
            reviewed.getBytes(StandardCharsets.US_ASCII));
    }
}
