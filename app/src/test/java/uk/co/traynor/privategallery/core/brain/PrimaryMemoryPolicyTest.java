package uk.co.traynor.privategallery.core.brain;

import org.junit.Test;
import java.util.UUID;

import uk.co.traynor.privategallery.core.brain.PrimaryMemoryPolicy.*;

public final class PrimaryMemoryPolicyTest {
    private static final UUID OWNER = new UUID(1, 1), OTHER = new UUID(1, 2);
    private static final UUID SESSION = new UUID(2, 1), CONSENT = new UUID(3, 1);
    private static final UUID ID = new UUID(4, 1);
    private static int checks;

    private static void verify(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }

    private static Authority authority(long generation) {
        return new Authority(OWNER, Space.PRIMARY, generation, SESSION, CONSENT, true);
    }

    private static Entry record(UUID id, long generation, long revision, Kind kind, Operation operation, String value) {
        return new Entry(OWNER, Space.PRIMARY, generation, id, revision, kind, operation, value);
    }

    private static Entry upsert(long revision, String value) {
        return record(ID, 1, revision, Kind.OWNER_PREFERENCE, Operation.UPSERT, value);
    }

    private static Result apply(State state, Authority a, Entry entry) {
        return PrimaryMemoryPolicy.apply(state, a, entry, new Review(a, entry, true));
    }

    private static void status(Result result, Status expected, State unchanged, String label) {
        verify(result.status() == expected, label + " status");
        if (unchanged != null) verify(result.state() == unchanged, label + " state unchanged");
    }

    @Test public void noImplicitAuthorityOrApproval() {
        State state = PrimaryMemoryPolicy.empty(OWNER);
        Entry entry = upsert(1, "Synthetic choice");
        Authority current = authority(1);
        for (Authority invalid : new Authority[] {
                null, Authority.disabled(OWNER, 1),
                new Authority(OWNER, Space.HIDDEN, 1, SESSION, CONSENT, true),
                new Authority(OTHER, Space.PRIMARY, 1, SESSION, CONSENT, true),
                new Authority(OWNER, Space.PRIMARY, 2, SESSION, CONSENT, true),
                new Authority(OWNER, Space.PRIMARY, 1, null, CONSENT, true),
                new Authority(OWNER, Space.PRIMARY, 1, SESSION, new UUID(0, 0), true)
        }) status(apply(state, invalid, entry), Status.DENIED, state, "invalid authority");
        status(PrimaryMemoryPolicy.apply(state, current, entry, null), Status.DENIED, state, "no review");
        status(PrimaryMemoryPolicy.apply(state, current, entry, new Review(current, entry, false)),
                Status.DENIED, state, "unconfirmed");
        status(PrimaryMemoryPolicy.apply(state, current, entry,
                new Review(current, upsert(1, "Changed synthetic choice"), true)),
                Status.DENIED, state, "changed submitted content");
        Authority revoked = new Authority(OWNER, Space.PRIMARY, 1, SESSION, new UUID(3, 2), true);
        status(PrimaryMemoryPolicy.apply(state, revoked, entry, new Review(current, entry, true)),
                Status.DENIED, state, "stale consent review");
        Authority replaced = new Authority(OWNER, Space.PRIMARY, 1, new UUID(2, 2), CONSENT, true);
        status(PrimaryMemoryPolicy.apply(state, replaced, entry, new Review(current, entry, true)),
                Status.DENIED, state, "stale session review");
        status(apply(state, current, new Entry(OWNER, Space.HIDDEN, 1, ID, 1, Kind.OWNER_TASK,
                Operation.UPSERT, "Synthetic")), Status.DENIED, state, "Hidden record");
        status(apply(state, current, new Entry(OTHER, Space.PRIMARY, 1, ID, 1, Kind.OWNER_TASK,
                Operation.UPSERT, "Synthetic")), Status.DENIED, state, "another owner record");
    }

    @Test public void boundedAndExplicitRecordKindsOnly() {
        State state = PrimaryMemoryPolicy.empty(OWNER);
        Authority a = authority(1);
        for (Kind kind : Kind.values()) {
            Entry entry = record(ID, 1, 1, kind, Operation.UPSERT, "Synthetic");
            boolean eligible = kind == Kind.OWNER_PREFERENCE || kind == Kind.OWNER_TASK
                    || kind == Kind.OWNER_CONVERSATION_SUMMARY;
            status(apply(state, a, entry), eligible ? Status.APPLIED : Status.DENIED,
                    eligible ? null : state, "kind " + kind);
        }
        for (String invalid : new String[] { null, "", "  ", "x".repeat(769),
                "é".repeat(385), "x\n", "x\u0000", "x\u202e", "\ud800" }) {
            status(apply(state, a, upsert(1, invalid)), Status.DENIED, state, "value format or size");
        }
        status(apply(state, a, upsert(1, "é".repeat(384))), Status.APPLIED, null, "UTF8 boundary");
        status(apply(state, a, upsert(1, "🙂".repeat(192))), Status.APPLIED, null, "surrogate pairs");
        status(apply(state, a, upsert(0, "Synthetic")), Status.DENIED, state, "zero revision");
        status(apply(state, a, upsert(PrimaryMemoryPolicy.MAX_REVISION + 1, "Synthetic")),
                Status.DENIED, state, "revision overflow");
        status(apply(state, a, record(null, 1, 1, Kind.OWNER_TASK, Operation.UPSERT, "Synthetic")),
                Status.DENIED, state, "missing record id");
        status(apply(state, a, record(ID, 2, 1, Kind.OWNER_TASK, Operation.UPSERT, "Synthetic")),
                Status.DENIED, state, "another generation");
        status(apply(state, a, record(ID, 1, 1, null, Operation.UPSERT, "Synthetic")),
                Status.DENIED, state, "missing kind");
        status(apply(state, a, record(ID, 1, 1, Kind.OWNER_TASK, null, "Synthetic")),
                Status.DENIED, state, "missing operation");
        status(apply(state, a, record(ID, 1, 1, Kind.OWNER_TASK, Operation.DELETE, "Synthetic")),
                Status.DENIED, state, "tombstone with payload");
    }

    @Test public void deterministicVersionsAndTombstones() {
        State empty = PrimaryMemoryPolicy.empty(OWNER);
        Authority a = authority(1);
        Entry first = upsert(1, "Synthetic one");
        status(apply(empty, a, upsert(2, "Synthetic two")), Status.GAP, empty, "first revision gap");
        status(apply(empty, a, record(ID, 1, 1, Kind.OWNER_PREFERENCE, Operation.DELETE, null)),
                Status.DENIED, empty, "unknown delete");
        Result created = apply(empty, a, first);
        status(created, Status.APPLIED, null, "create");
        State one = created.state();
        verify(PrimaryMemoryPolicy.retainedCount(empty, a) == 0 && first.equals(PrimaryMemoryPolicy.visibleEntry(one, a, ID)), "immutable previous state");
        verify(PrimaryMemoryPolicy.visibleEntry(one, Authority.disabled(OWNER, 1), ID) == null,
                "opt-out cannot read stored entry");
        verify(PrimaryMemoryPolicy.retainedCount(one, Authority.disabled(OWNER, 1)) == -1,
                "opt-out cannot read count");
        Authority hidden = new Authority(OWNER, Space.HIDDEN, 1, SESSION, CONSENT, true);
        verify(PrimaryMemoryPolicy.visibleEntry(one, hidden, ID) == null
                && PrimaryMemoryPolicy.retainedCount(one, hidden) == -1, "Hidden cannot read inventory or record");
        verify(!first.toString().contains("Synthetic one"), "diagnostic entry string is redacted");
        status(apply(one, a, first), Status.IDEMPOTENT, one, "identical retry");
        status(apply(one, a, upsert(1, "Synthetic different")), Status.CONFLICT, one, "same revision conflict");
        status(apply(one, a, upsert(3, "Synthetic three")), Status.GAP, one, "revision gap");
        status(apply(one, a, record(ID, 1, 2, Kind.OWNER_TASK, Operation.UPSERT, "Synthetic")),
                Status.CONFLICT, one, "kind swap");
        Result updated = apply(one, a, upsert(2, "Synthetic two"));
        status(updated, Status.APPLIED, null, "update");
        State two = updated.state();
        status(apply(two, a, first), Status.STALE, two, "older replay");
        Entry tombstone = record(ID, 1, 3, Kind.OWNER_PREFERENCE, Operation.DELETE, null);
        Result deleted = apply(two, a, tombstone);
        status(deleted, Status.APPLIED, null, "delete");
        State three = deleted.state();
        verify(PrimaryMemoryPolicy.visibleEntry(three, a, ID) == null && PrimaryMemoryPolicy.retainedCount(three, a) == 1, "tombstone no payload");
        status(apply(three, a, tombstone), Status.IDEMPOTENT, three, "identical delete retry");
        status(apply(three, a, upsert(4, "Synthetic resurrect")), Status.CONFLICT, three, "no resurrection");
        status(apply(three, a, upsert(2, "Synthetic replay")), Status.STALE, three, "older upsert after delete");
    }

    @Test public void capacityAndResetDoNotImplicitlyReviveOldAuthority() {
        Authority a = authority(1);
        State state = PrimaryMemoryPolicy.empty(OWNER);
        for (int i = 1; i <= PrimaryMemoryPolicy.MAX_RECORDS; i++) {
            Result r = apply(state, a, record(new UUID(40, i), 1, 1, Kind.OWNER_TASK,
                    Operation.UPSERT, "Synthetic"));
            status(r, Status.APPLIED, null, "bounded insert");
            state = r.state();
        }
        status(apply(state, a, upsert(1, "Synthetic")), Status.CAPACITY, state, "record capacity");
        Result deleted = apply(state, a, record(new UUID(40, 1), 1, 2, Kind.OWNER_TASK, Operation.DELETE, null));
        status(deleted, Status.APPLIED, null, "capacity tombstone");
        state = deleted.state();
        status(apply(state, a, upsert(1, "Synthetic")), Status.CAPACITY, state, "tombstone retains slot");
        status(PrimaryMemoryPolicy.reset(state, a, new ResetReview(a, 1, false)),
                Status.DENIED, state, "unconfirmed reset");
        status(PrimaryMemoryPolicy.reset(state, a, new ResetReview(a, 2, true)),
                Status.DENIED, state, "stale reset");
        Result reset = PrimaryMemoryPolicy.reset(state, a, new ResetReview(a, 1, true));
        status(reset, Status.APPLIED, null, "reset");
        State fresh = reset.state();
        verify(fresh.generation() == 2 && PrimaryMemoryPolicy.retainedCount(fresh, authority(2)) == 0, "new generation and empty state");
        status(apply(fresh, a, upsert(1, "Synthetic")), Status.DENIED, fresh, "retired authority");
        status(apply(fresh, authority(2), upsert(1, "Synthetic")), Status.DENIED, fresh, "retired entry");
        status(PrimaryMemoryPolicy.reset(fresh, a, new ResetReview(a, 1, true)),
                Status.DENIED, fresh, "retired reset");
        Authority next = new Authority(OWNER, Space.PRIMARY, 2, new UUID(2, 3), new UUID(3, 3), true);
        Entry newEntry = record(ID, 2, 1, Kind.OWNER_TASK, Operation.UPSERT, "Synthetic new");
        status(apply(fresh, next, newEntry), Status.APPLIED, null, "explicit new generation review");
    }

    public static void main(String[] args) {
        PrimaryMemoryPolicyTest test = new PrimaryMemoryPolicyTest();
        test.noImplicitAuthorityOrApproval();
        test.boundedAndExplicitRecordKindsOnly();
        test.deterministicVersionsAndTombstones();
        test.capacityAndResetDoNotImplicitlyReviveOldAuthority();
        System.out.println("Primary memory policy: " + checks + " checks passed in 4 test methods");
    }
}
