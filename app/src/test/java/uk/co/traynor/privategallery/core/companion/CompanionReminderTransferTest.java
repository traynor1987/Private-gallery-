package uk.co.traynor.privategallery.core.companion;

public final class CompanionReminderTransferTest {
    private static final CompanionMessageReminderPolicy.Suggestion APPROVED =
        CompanionMessageReminderPolicy.suggest(
            new CompanionMessageReminderPolicy.ReviewState(true,true,true,true,false,false,false),
            () -> "Can you buy bread?").orElseThrow();

    @org.junit.Test public void exactOwnerApprovedTitleIsSingleUse() {
        require(CompanionReminderTransfer.issue(APPROVED,false,true,0) == null);
        require(CompanionReminderTransfer.issue(APPROVED,true,false,0) == null);
        require(CompanionReminderTransfer.issue(null,true,true,0) == null);
        var transfer = ticket();
        require("buy bread".equals(transfer.review(101,true)));
        require(!transfer.toString().contains("bread"));
        require("buy bread".equals(transfer.apply("buy bread",102,true,true)));
        require(transfer.review(103,true) == null);
        require(transfer.apply("buy bread",104,true,true) == null);
    }

    @org.junit.Test public void revokedExpiredChangedOrUnconfirmedTransferFailsClosed() {
        var denied = ticket();
        require(denied.review(101,false) == null);
        require(denied.review(102,true) == null);
        var expired = ticket();
        require(expired.review(100+CompanionReminderTransfer.EXPIRY_MS,true) == null);
        require(expired.review(101,true) == null);
        var rolledBack = ticket();
        require(rolledBack.review(99,true) == null);
        var unreviewed = ticket();
        require(unreviewed.apply("buy bread",101,true,true) == null);
        var changed = ticket();
        require(changed.review(101,true) != null);
        require(changed.apply("buy rolls",101,true,true) == null);
        require(changed.apply("buy bread",102,true,true) == null);
        var unconfirmed = ticket();
        require(unconfirmed.review(101,true) != null);
        require(unconfirmed.apply("buy bread",101,true,false) == null);
        require(unconfirmed.review(102,true) == null);
        var revokedBeforeApply = ticket();
        require(revokedBeforeApply.review(101,true) != null);
        require(revokedBeforeApply.apply("buy bread",102,false,true) == null);
        var cancelled = ticket();
        cancelled.discard();
        require(cancelled.review(102,true) == null);
    }
    private static CompanionReminderTransfer ticket() {
        return CompanionReminderTransfer.issue(APPROVED,true,true,100);
    }
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("Approved transfer gate failed");
    }
    public static void main(String[] args) {
        var test = new CompanionReminderTransferTest();
        test.exactOwnerApprovedTitleIsSingleUse();
        test.revokedExpiredChangedOrUnconfirmedTransferFailsClosed();
    }
}
