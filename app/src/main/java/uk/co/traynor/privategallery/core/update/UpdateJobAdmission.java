package uk.co.traynor.privategallery.core.update;

/** Pure admission checks shared with the platform scheduler. No persisted bit grants verification. */
final class UpdateJobAdmission {
    static boolean canSchedule(boolean production, boolean writer, boolean admitted,
                               boolean scheduled, boolean discardPending, boolean notifications) {
        return production && !writer && !admitted && !scheduled && !discardPending && notifications;
    }
    static boolean canStart(boolean production, boolean userInitiated, boolean writer,
                            String persistedTicket, String deliveredTicket, boolean discardPending) {
        return production && userInitiated && !writer && !discardPending &&
                deliveredTicket != null && !deliveredTicket.isEmpty() && deliveredTicket.equals(persistedTicket);
    }
    static boolean currentJob(String persistedTicket, String schedulerTicket, boolean discardPending) {
        return !discardPending && persistedTicket != null && persistedTicket.equals(schedulerTicket);
    }
    private UpdateJobAdmission() {}
}
