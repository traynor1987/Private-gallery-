package uk.co.traynor.privategallery.launcher;

/** Presentation key for already scoped carrier records; separate provider ID namespaces. */
public final class NativeHistoryTimelineKey implements Comparable<NativeHistoryTimelineKey> {
    private final boolean sms;
    private final long id;
    private final long epochMillis;

    private NativeHistoryTimelineKey(boolean sms, long id, long epochMillis) {
        this.sms = sms;
        this.id = id;
        this.epochMillis = epochMillis;
    }

    public static NativeHistoryTimelineKey sms(long id, long epochMillis) {
        if (id < 0 || epochMillis < 0) return null;
        return new NativeHistoryTimelineKey(true, id, epochMillis);
    }

    public static NativeHistoryTimelineKey mms(long id, long seconds) {
        if (id < 0 || seconds < 0 || seconds > Long.MAX_VALUE / 1000L) return null;
        return new NativeHistoryTimelineKey(false, id, seconds * 1000L);
    }

    public long getEpochMillis() { return epochMillis; }
    public String getStableId() { return (sms ? "sms-" : "mms-") + id; }

    @Override public int compareTo(NativeHistoryTimelineKey other) {
        int time = Long.compare(other.epochMillis, epochMillis);
        if (time != 0) return time;
        if (sms != other.sms) return sms ? -1 : 1;
        return Long.compare(other.id, id);
    }
}
