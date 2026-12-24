package uk.co.traynor.privategallery.core.companion;

import java.util.Arrays;

/** Ephemeral single-use transfer of an owner-approved action title, never a source message/ID.
 * The caller must separately enforce fresh Primary authentication and foreground mode.
 * No persisted state, no intent extras, no task creation or implicit date inference.
 */
public final class CompanionReminderTransfer {
    public static final long EXPIRY_MS = 60_000L;
    private final long createdAt;
    private char[] title;
    private boolean reviewed;

    private CompanionReminderTransfer(String approvedTitle, long createdAt) {
        this.title = approvedTitle.toCharArray();
        this.createdAt = createdAt;
    }

    public static CompanionReminderTransfer issue(CompanionMessageReminderPolicy.Suggestion approved,
            boolean sourceAuthority, boolean explicitTransfer, long now) {
        if (approved == null || !sourceAuthority || !explicitTransfer || now < 0) return null;
        return new CompanionReminderTransfer(approved.excerpt(), now);
    }

    private boolean available(long now, boolean freshPrimaryForeground) {
        if (title == null) return false;
        if (!freshPrimaryForeground || now < createdAt || now - createdAt >= EXPIRY_MS) {
            discard();
            return false;
        }
        return true;
    }

    /** Review after fresh Primary admission. No draft or durable task is created by this call. */
    public synchronized String review(long now, boolean freshPrimaryForeground) {
        if (!available(now, freshPrimaryForeground)) return null;
        reviewed = true;
        return new String(title);
    }

    public synchronized boolean stillReviewable(long now, boolean freshPrimaryForeground) {
        return available(now, freshPrimaryForeground) && reviewed;
    }

    /** Apply only the exact reviewed title and only once; all failures retire the ticket. */
    public synchronized String apply(String reviewedTitle, long now, boolean freshPrimaryForeground,
            boolean explicitApply) {
        if (!available(now, freshPrimaryForeground) || !reviewed || !explicitApply || reviewedTitle == null ||
                reviewedTitle.length() != title.length) {
            discard();
            return null;
        }
        for (int i = 0; i < title.length; i++) {
            if (reviewedTitle.charAt(i) != title[i]) { discard(); return null; }
        }
        String result = new String(title);
        discard();
        return result;
    }

    public synchronized void discard() {
        if (title != null) Arrays.fill(title, '\0');
        title = null;
        reviewed = false;
    }
}
