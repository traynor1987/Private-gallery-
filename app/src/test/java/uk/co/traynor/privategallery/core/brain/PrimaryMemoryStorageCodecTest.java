package uk.co.traynor.privategallery.core.brain;

import org.junit.Test;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;
import uk.co.traynor.privategallery.core.brain.PrimaryMemoryPolicy.*;

public final class PrimaryMemoryStorageCodecTest {
    private static final UUID OWNER = new UUID(1, 1), FIRST = new UUID(2, 1), SECOND = new UUID(2, 2);
    private static final Authority CURRENT = new Authority(OWNER, Space.PRIMARY, 1,
            new UUID(3, 1), new UUID(4, 1), true);
    private static int checks;
    private static void verify(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }
    private static State change(State state, UUID id, long revision, Operation op, String value) {
        Entry entry = new Entry(OWNER, Space.PRIMARY, 1, id, revision, Kind.OWNER_TASK, op, value);
        Result result = PrimaryMemoryPolicy.apply(state, CURRENT, entry, new Review(CURRENT, entry, true));
        verify(result.status() == Status.APPLIED, "synthetic record");
        return result.state();
    }
    private static State fixture() {
        State state = change(PrimaryMemoryPolicy.empty(OWNER), SECOND, 1, Operation.UPSERT, "Synthetic second");
        state = change(state, FIRST, 1, Operation.UPSERT, "Synthetic café");
        return change(state, SECOND, 2, Operation.DELETE, null);
    }
    private static void reject(byte[] bytes) {
        try { PrimaryMemoryPolicy.decodeStorage(bytes); throw new AssertionError("malformed snapshot accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    @Test public void exactRoundTripPreservesTombstonesAndCanonicalOrdering() {
        State state = fixture();
        byte[] bytes = PrimaryMemoryPolicy.encodeStorage(state);
        State restored = PrimaryMemoryPolicy.decodeStorage(bytes);
        verify(Arrays.equals(bytes, PrimaryMemoryPolicy.encodeStorage(restored)), "canonical round trip");
        verify(PrimaryMemoryPolicy.retainedCount(restored, CURRENT) == 2, "tombstone inventory");
        verify("Synthetic café".equals(PrimaryMemoryPolicy.visibleEntry(restored, CURRENT, FIRST).value()), "visible text");
        verify(PrimaryMemoryPolicy.visibleEntry(restored, CURRENT, SECOND) == null, "hidden tombstone payload");
        Entry revive = new Entry(OWNER, Space.PRIMARY, 1, SECOND, 3, Kind.OWNER_TASK, Operation.UPSERT, "Synthetic revive");
        verify(PrimaryMemoryPolicy.apply(restored, CURRENT, revive, new Review(CURRENT, revive, true)).status()
                == Status.CONFLICT, "tombstone no resurrection");
        State alternate = change(PrimaryMemoryPolicy.empty(OWNER), FIRST, 1, Operation.UPSERT, "Synthetic café");
        alternate = change(alternate, SECOND, 1, Operation.UPSERT, "Synthetic second");
        alternate = change(alternate, SECOND, 2, Operation.DELETE, null);
        verify(Arrays.equals(bytes, PrimaryMemoryPolicy.encodeStorage(alternate)), "independent insertion order");
    }
    @Test public void corruptTruncatedUnknownAndDuplicateRowsRefuse() {
        byte[] source = PrimaryMemoryPolicy.encodeStorage(fixture());
        for (int n = 0; n < source.length; n++) reject(Arrays.copyOf(source, n));
        reject(Arrays.copyOf(source, source.length + 1));
        byte[] changed = source.clone(); changed[3] = 2; reject(changed);
        changed = source.clone(); ByteBuffer.wrap(changed).putInt(28, 257); reject(changed);
        changed = source.clone(); changed[56] = 99; reject(changed); // first kind
        changed = source.clone(); changed[57] = 99; reject(changed); // first operation
        changed = source.clone(); changed[60] = (byte) 0xFF; reject(changed); // malformed UTF-8
        int length = Short.toUnsignedInt(ByteBuffer.wrap(source).getShort(58));
        int second = 60 + length;
        changed = source.clone(); System.arraycopy(changed, 32, changed, second, 16); reject(changed); // duplicate ID
        changed = source.clone(); ByteBuffer.wrap(changed).putLong(second + 16, 1); reject(changed); // impossible deletion
        reject(new byte[PrimaryMemoryPolicy.MAX_SNAPSHOT_BYTES + 1]);
    }
    @Test public void resetGenerationAndExactCapacityRoundTrip() {
        State state = PrimaryMemoryPolicy.empty(OWNER);
        for (int n = 0; n < PrimaryMemoryPolicy.MAX_RECORDS; n++)
            state = change(state, new UUID(50, n + 1), 1, Operation.UPSERT, "x".repeat(PrimaryMemoryPolicy.MAX_VALUE_BYTES));
        byte[] max = PrimaryMemoryPolicy.encodeStorage(state);
        verify(max.length == PrimaryMemoryPolicy.MAX_SNAPSHOT_BYTES, "exact snapshot limit");
        verify(PrimaryMemoryPolicy.retainedCount(PrimaryMemoryPolicy.decodeStorage(max), CURRENT)
                == PrimaryMemoryPolicy.MAX_RECORDS, "capacity round trip");
        Result reset = PrimaryMemoryPolicy.reset(state, CURRENT, new ResetReview(CURRENT, 1, true));
        State fresh = PrimaryMemoryPolicy.decodeStorage(PrimaryMemoryPolicy.encodeStorage(reset.state()));
        verify(fresh.generation() == 2 && PrimaryMemoryPolicy.retainedCount(fresh, CURRENT) == -1, "old generation denied");
        Authority next = new Authority(OWNER, Space.PRIMARY, 2, new UUID(3, 2), new UUID(4, 2), true);
        verify(PrimaryMemoryPolicy.retainedCount(fresh, next) == 0, "new generation empty");
    }
    public static void main(String[] args) {
        PrimaryMemoryStorageCodecTest test = new PrimaryMemoryStorageCodecTest();
        test.exactRoundTripPreservesTombstonesAndCanonicalOrdering();
        test.corruptTruncatedUnknownAndDuplicateRowsRefuse();
        test.resetGenerationAndExactCapacityRoundTrip();
        System.out.println("Primary memory storage codec: " + checks + " checks passed in 3 test methods");
    }
}
