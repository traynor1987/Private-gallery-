package uk.co.traynor.privategallery.core.companion;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Objects;

/** In-process binding only. Identifiers and a digest of the exact ordered,
 * sanitized bodies; never serialize or log it. No body, reply or provider grant. */
public final class CompanionContextBinding {
    private final String receipt, source, conversationId;
    private final List<String> contextReceipts;
    private final byte[] digest;

    private CompanionContextBinding(String receipt, String source, String conversationId,
                                    List<String> contextReceipts, byte[] digest) {
        this.receipt = receipt; this.source = source; this.conversationId = conversationId;
        this.contextReceipts = List.copyOf(contextReceipts); this.digest = digest;
    }

    public static CompanionContextBinding capture(String receipt, String source, String conversationId,
                                                    List<String> contextReceipts, List<String> bodies) {
        Objects.requireNonNull(receipt); Objects.requireNonNull(source);
        if (contextReceipts.isEmpty() || contextReceipts.size() != bodies.size() ||
            !receipt.equals(contextReceipts.get(contextReceipts.size() - 1)) ||
            contextReceipts.stream().distinct().count() != contextReceipts.size())
            throw new IllegalArgumentException("Invalid ordered context binding");
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String body : bodies) {
                // Hash exact UTF-16 code units, not a lossy replacement encoding.
                int length = Objects.requireNonNull(body).length();
                md.update(ByteBuffer.allocate(4).putInt(length).array());
                for (int i = 0; i < length; i++) {
                    char unit = body.charAt(i);
                    md.update((byte) (unit >>> 8));
                    md.update((byte) unit);
                }
            }
            return new CompanionContextBinding(receipt, source, conversationId, contextReceipts, md.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Context binding unavailable", impossible);
        }
    }

    public String receipt() { return receipt; }
    public boolean matches(CompanionContextBinding other) {
        return other != null && receipt.equals(other.receipt) && source.equals(other.source) &&
            Objects.equals(conversationId, other.conversationId) && contextReceipts.equals(other.contextReceipts) &&
            MessageDigest.isEqual(digest, other.digest);
    }
    @Override public String toString() { return "CompanionContextBinding(redacted)"; }
}
