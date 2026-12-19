package uk.co.traynor.privategallery.core.vault;

/** Transfer receipts and counts are presentation metadata, scoped to the original vault lease. */
public final class PhoneTransferStatusPolicy {
    private PhoneTransferStatusPolicy(){}
    public static boolean current(long generation,long activeGeneration,boolean ownerHidden,
                                  boolean activeHidden,boolean authenticated,boolean gallery,
                                  boolean hiddenVisible,boolean primarySourceReview) {
        return generation >= 0 && generation == activeGeneration && ownerHidden == activeHidden
            && authenticated && gallery && !hiddenVisible && !primarySourceReview;
    }
}
