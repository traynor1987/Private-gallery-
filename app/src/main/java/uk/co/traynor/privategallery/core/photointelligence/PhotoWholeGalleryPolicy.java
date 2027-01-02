package uk.co.traynor.privategallery.core.photointelligence;

import java.util.List;

/** Pure policy shared by the actual owner enrollment and encrypted journal. */
final class PhotoWholeGalleryPolicy {
    private PhotoWholeGalleryPolicy() {}
    static boolean newAuthority(long now,long authAt,boolean full,boolean unlocked) {
        return authAt>0 && now>=authAt && now-authAt<=60_000L && full && unlocked;
    }
    static boolean live(boolean sameOwner,long now,long expiry,boolean full,boolean unlocked) {
        return sameOwner && now>=0 && now<expiry && full && unlocked;
    }
    static boolean sameSnapshot(List<?> saved,List<?> current) {
        return saved!=null && !saved.isEmpty() && saved.equals(current);
    }
    static boolean canAdvance(int volume,int volumes,long last,long next) {
        return volume>=0 && volume<volumes && last>=0 && next>last;
    }
    static boolean committedRow(int ordinal,int committedCount) {
        return ordinal>=0 && ordinal<committedCount;
    }
}
