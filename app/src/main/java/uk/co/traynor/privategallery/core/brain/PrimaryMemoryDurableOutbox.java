package uk.co.traynor.privategallery.core.brain;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Objects;
import java.util.Base64;
import java.util.UUID;

/**
 * One explicitly reviewed sealed Primary-memory snapshot and its exact durable
 * receipt. Synthetic only; the caller must provide actual authenticated
 * consent/session authority before any user-data activation. No transport.
 */
final class PrimaryMemoryDurableOutbox {
    private final PrimaryMemoryDurableWitness witness;
    PrimaryMemoryDurableOutbox(PrimaryMemoryDurableWitness witness) { this.witness = witness; }
    enum Phase { PENDING, ACKNOWLEDGED, REVOKED }
    private record State(UUID owner, UUID consent, PrimaryMemorySyncPolicy.Cursor cursor,
                         long localRevision, Phase phase, String digest, String sealed, String routeBinding) {
        @Override public String toString() { return "MemoryOutboxState[redacted]"; }
    }
    private static boolean validId(UUID value) {
        return value != null && (value.getMostSignificantBits() != 0 || value.getLeastSignificantBits() != 0);
    }
    private static boolean permitted(PrimaryMemoryPolicy.Authority current, State state) {
        return current != null && current.optedIn() && current.space() == PrimaryMemoryPolicy.Space.PRIMARY
                && validId(current.owner()) && validId(current.consentRevision()) && validId(current.sessionRevision())
                && state != null && current.owner().equals(state.owner())
                && current.consentRevision().equals(state.consent()) && current.generation() == state.cursor().generation();
    }
    private record Loaded(PrimaryMemoryDurableWitness.Record record, State state) {}
    private Loaded load() {
        var record = witness.read();
        if (record == null) return null;
        byte[] bytes = record.payload();
        try {
            State state = decode(bytes);
            if (record.retired() != (state.phase() == Phase.REVOKED)) return null;
            return new Loaded(record, state);
        } catch (Exception invalid) { return null; }
        finally { Arrays.fill(bytes, (byte) 0); }
    }
    /** Metadata bound to the authenticated local Space witness, not an access grant.
     * A real caller must mint new current owner/session authority after explicit review. */
    record ReviewContext(UUID owner, UUID consent, PrimaryMemorySyncPolicy.Cursor cursor,
                         long localRevision, Phase phase, String digest, String routeBinding) {
        // Legacy synthetic fixtures had no remote-route authority.
        ReviewContext(UUID owner, UUID consent, PrimaryMemorySyncPolicy.Cursor cursor, long localRevision, Phase phase, String digest) {
            this(owner, consent, cursor, localRevision, phase, digest, null);
        }
        @Override public String toString() { return "MemoryOutboxReviewContext[redacted]"; }
    }
    ReviewContext reviewContext(boolean explicitReview) {
        Loaded loaded = explicitReview ? load() : null;
        if (loaded == null) return null;
        State state = loaded.state();
        return new ReviewContext(state.owner(), state.consent(), state.cursor(),
                state.localRevision(), state.phase(), state.digest(), state.routeBinding());
    }
    /** Requires exact still-current reviewed session envelope, never auto-seals or reads local records. */
    boolean stage(PrimaryMemoryPolicy.Authority current, PrimaryMemorySyncPolicy.Session reviewed,
                  long localRevision, boolean explicitQueueApproval) {
        return stage(current, reviewed, localRevision, explicitQueueApproval, null);
    }
    /** A null binding is only unbound local/synthetic evidence and must never authorize remote I/O. */
    boolean stage(PrimaryMemoryPolicy.Authority current, PrimaryMemorySyncPolicy.Session reviewed,
                  long localRevision, boolean explicitQueueApproval, String routeBinding) {
        if (!explicitQueueApproval || reviewed == null || current == null || localRevision <= 0
                || (routeBinding != null && !routeBinding.matches("[0-9a-f]{64}"))) return false;
        // Serialize immutable queue publication with Session.retire()/acknowledge().
        // A staged durable record still requires fresh explicit review to reopen.
        synchronized (reviewed) { return stageReviewed(current, reviewed, localRevision, routeBinding); }
    }
    private boolean stageReviewed(PrimaryMemoryPolicy.Authority current, PrimaryMemorySyncPolicy.Session reviewed,
                                  long localRevision, String routeBinding) {
        var sealed = reviewed.retry(current, localRevision);
        if (sealed == null) return false;
        State next = new State(current.owner(), current.consentRevision(), sealed.cursor(),
                localRevision, Phase.PENDING, sealed.digest(), sealed.envelope(), routeBinding);
        if (!permitted(current, next) || !valid(next)) return false;
        Loaded previous = load();
        if (previous == null && sealed.cursor().revision() != 1) return false;
        if (previous != null) {
            if (!permitted(current, previous.state()) || previous.state().phase() == Phase.REVOKED
                || !previous.state().cursor().stream().equals(next.cursor().stream())
                || !Objects.equals(previous.state().routeBinding(), next.routeBinding())) return false;
            if (previous.state().phase() == Phase.PENDING) return previous.state().equals(next);
            if (next.cursor().revision() != previous.state().cursor().revision() + 1
                || localRevision < previous.state().localRevision()) return false;
        }
        // Re-read the exact reviewed immutable envelope before the witness publication.
        if (!sealed.equals(reviewed.retry(current, localRevision))) return false;
        byte[] bytes = encode(next);
        try {
            return (previous == null ? witness.initialize(bytes, true)
                : witness.replace(previous.record(), bytes, true)) != null;
        } finally { Arrays.fill(bytes, (byte) 0); }
    }
    /** Explicit review after reopen. Does not authorize dispatch, decrypt or restore any memory. */
    PrimaryMemorySyncPolicy.Sealed pending(PrimaryMemoryPolicy.Authority current, long localRevision,
                                          boolean explicitReview) {
        Loaded loaded = explicitReview ? load() : null;
        if (loaded == null || !permitted(current, loaded.state()) || loaded.state().phase() != Phase.PENDING
                || localRevision != loaded.state().localRevision()) return null;
        var value = loaded.state();
        return new PrimaryMemorySyncPolicy.Sealed(value.cursor(), value.sealed(), value.digest());
    }
    boolean acknowledge(PrimaryMemoryPolicy.Authority current, long localRevision, PrimaryMemorySyncPolicy.Receipt receipt,
                        boolean explicitReceiptReview) {
        Loaded loaded = explicitReceiptReview ? load() : null;
        if (loaded == null || !permitted(current, loaded.state()) || loaded.state().phase() != Phase.PENDING
                || localRevision != loaded.state().localRevision() || receipt == null || !"active".equals(receipt.state())
                || !loaded.state().cursor().equals(receipt.cursor()) || !loaded.state().digest().equals(receipt.digest())) return false;
        State value = loaded.state();
        State next = new State(value.owner(), value.consent(), value.cursor(), value.localRevision(),
                Phase.ACKNOWLEDGED, value.digest(), null, value.routeBinding());
        byte[] bytes = encode(next);
        try { return witness.replace(loaded.record(), bytes, true) != null; }
        finally { Arrays.fill(bytes, (byte) 0); }
    }
    /** Clears local ciphertext/digest and keeps only a metadata terminal revocation candidate. */
    boolean revoke(PrimaryMemoryPolicy.Authority current, boolean explicitReview) {
        Loaded loaded = explicitReview ? load() : null;
        if (loaded == null || !permitted(current, loaded.state()) || loaded.state().phase() == Phase.REVOKED) return false;
        State value = loaded.state();
        State next = new State(value.owner(), value.consent(), value.cursor(), value.localRevision(),
                Phase.REVOKED, null, null, value.routeBinding());
        byte[] bytes = encode(next);
        try { return witness.retire(loaded.record(), bytes, true) != null; }
        finally { Arrays.fill(bytes, (byte) 0); }
    }
    /** Only a future separately authenticated remote-revoke flow may send this identifier. */
    UUID revocationCandidate(PrimaryMemoryPolicy.Authority current, boolean explicitReview) {
        Loaded loaded = explicitReview ? load() : null;
        return loaded != null && permitted(current, loaded.state()) && loaded.state().phase() == Phase.REVOKED
                ? loaded.state().cursor().stream() : null;
    }
    private static boolean valid(State state) {
        var cursor = state.cursor();
        if (!validId(state.owner()) || !validId(state.consent()) || cursor == null || !validId(cursor.stream())
            || cursor.generation() < 1 || cursor.generation() > PrimaryMemoryPolicy.MAX_REVISION
            || cursor.revision() < 1 || cursor.revision() > PrimaryMemoryPolicy.MAX_REVISION
            || state.localRevision() <= 0 || state.phase() == null
            || (state.routeBinding() != null && !state.routeBinding().matches("[0-9a-f]{64}"))) return false;
        if (state.phase() == Phase.REVOKED) return state.digest() == null && state.sealed() == null;
        if (state.digest() == null || !state.digest().matches("[0-9a-f]{64}")) return false;
        if (state.phase() == Phase.ACKNOWLEDGED) return state.sealed() == null;
        if (state.sealed() == null || state.sealed().length() > 4 * ((PrimaryMemorySyncPolicy.MAX_ENVELOPE + 2) / 3)) return false;
        byte[] bytes = null, digest = null;
        try {
            bytes = Base64.getDecoder().decode(state.sealed());
            if (bytes.length < 60 || bytes.length > PrimaryMemorySyncPolicy.MAX_ENVELOPE
                    || !Base64.getEncoder().encodeToString(bytes).equals(state.sealed())) return false;
            digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder hex = new StringBuilder(64);
            for (byte b : digest) hex.append("0123456789abcdef".charAt((b & 255) >>> 4)).append("0123456789abcdef".charAt(b & 15));
            return state.digest().contentEquals(hex);
        } catch (Exception invalid) { return false; }
        finally { if (bytes != null) Arrays.fill(bytes, (byte) 0); if (digest != null) Arrays.fill(digest, (byte) 0); }
    }
    private static void writeId(DataOutputStream out, UUID id) throws IOException {
        out.writeLong(id.getMostSignificantBits()); out.writeLong(id.getLeastSignificantBits());
    }
    private static UUID readId(DataInputStream in) throws IOException { return new UUID(in.readLong(), in.readLong()); }
    private static void field(DataOutputStream out, String value) throws IOException {
        if (value == null) { out.writeInt(-1); return; }
        byte[] bytes = value.getBytes(StandardCharsets.US_ASCII);
        try { out.writeInt(bytes.length); out.write(bytes); } finally { Arrays.fill(bytes, (byte) 0); }
    }
    private static String field(DataInputStream in, int max) throws IOException {
        int size = in.readInt();
        if (size == -1) return null;
        if (size < 1 || size > max || size > in.available()) throw new IOException("Invalid outbox field");
        byte[] bytes = in.readNBytes(size);
        try {
            for (byte b : bytes) if (b < 0 || b > 126) throw new IOException("Invalid outbox field");
            return new String(bytes, StandardCharsets.US_ASCII);
        } finally { Arrays.fill(bytes, (byte) 0); }
    }
    private static byte[] encode(State state) {
        if (!valid(state)) throw new IllegalArgumentException("Invalid outbox record");
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeInt(2); writeId(out,state.owner()); writeId(out,state.consent()); writeId(out,state.cursor().stream());
            out.writeLong(state.cursor().generation()); out.writeLong(state.cursor().revision()); out.writeLong(state.localRevision());
            out.writeByte(switch (state.phase()) { case PENDING -> 1; case ACKNOWLEDGED -> 2; case REVOKED -> 3; });
            field(out,state.digest()); field(out,state.sealed()); field(out,state.routeBinding());
        } catch (IOException impossible) { throw new IllegalArgumentException("Invalid outbox record", impossible); }
        return buffer.toByteArray();
    }
    private static State decode(byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            int version = in.readInt();
            if (version != 1 && version != 2) throw new IOException("Invalid outbox version");
            UUID owner = readId(in), consent = readId(in), stream = readId(in);
            var cursor = new PrimaryMemorySyncPolicy.Cursor(stream, in.readLong(), in.readLong());
            long revision = in.readLong();
            Phase phase = switch(in.readUnsignedByte()) {
                case 1 -> Phase.PENDING; case 2 -> Phase.ACKNOWLEDGED; case 3 -> Phase.REVOKED;
                default -> throw new IOException("Invalid phase");
            };
            State state = new State(owner,consent,cursor,revision,phase,field(in,64),
                    field(in,4*((PrimaryMemorySyncPolicy.MAX_ENVELOPE+2)/3)), version == 2 ? field(in,64) : null);
            if (in.available() != 0 || !valid(state)) throw new IOException("Invalid outbox record");
            return state;
        }
    }
}

